package io.quarkiverse.ipfs.runtime;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.net.ssl.SSLContext;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.DefaultClientTlsStrategy;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.io.CloseMode;
import org.apache.hc.core5.util.Timeout;
import org.eclipse.microprofile.context.ManagedExecutor;
import org.eclipse.microprofile.context.ThreadContext;
import org.jboss.logging.Logger;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.ipfs.cid.Cid;
import io.quarkiverse.ipfs.runtime.config.IpfsRuntimeConfig;
import io.quarkus.tls.CertificateUpdatedEvent;
import io.quarkus.tls.TlsConfiguration;
import io.quarkus.tls.TlsConfigurationRegistry;
import io.smallrye.context.api.ManagedExecutorConfig;
import io.smallrye.context.api.NamedInstance;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpClientOptions;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpClientResponse;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpVersion;
import io.vertx.core.http.RequestOptions;

/** CDI client for reading raw blocks and transferring UnixFS files through a configured Kubo HTTP RPC server. */
public class KuboClient {
    private static final int MAX_SMALL_RPC_RESPONSE_BYTES = 4096;
    private static final int MAX_DIRECTORY_RESPONSE_BYTES = 1024 * 1024;
    private static final Duration READINESS_TIMEOUT = Duration.ofSeconds(2);
    private static final Logger LOG = Logger.getLogger(KuboClient.class);

    private final Vertx vertx;
    private final Optional<String> tlsName;
    private final Set<Transport> transports = new HashSet<>();
    private Transport currentTransport;
    private final ManagedExecutor executor;
    private final KuboMetrics metrics;
    private final String rpcBase;
    private final Duration timeout;
    private final Optional<String> bearerToken;

    @Inject
    KuboClient(IpfsRuntimeConfig config,
            @ManagedExecutorConfig(cleared = ThreadContext.TRANSACTION) @NamedInstance(IpfsExecutors.NAME) ManagedExecutor executor,
            Vertx vertx, TlsConfigurationRegistry tlsRegistry, KuboMetrics metrics) {
        this.vertx = vertx;
        this.executor = executor;
        this.metrics = metrics;
        var kubo = config.kubo();
        URI url = kubo.apiUrl();
        if (!("http".equalsIgnoreCase(url.getScheme()) || "https".equalsIgnoreCase(url.getScheme()))
                || url.getHost() == null || url.getRawUserInfo() != null || url.getRawQuery() != null
                || url.getRawFragment() != null) {
            throw new IllegalArgumentException(
                    "quarkus.ipfs.kubo.api-url must be an HTTP(S) base URL without credentials, query or fragment");
        }
        timeout = kubo.timeout();
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("quarkus.ipfs.kubo.timeout must be positive");
        }
        bearerToken = kubo.bearerToken();
        if (bearerToken.filter(token -> !token.matches("[a-zA-Z0-9._~+/-]+=*")).isPresent()) {
            throw new IllegalArgumentException("quarkus.ipfs.kubo.bearer-token has invalid characters");
        }
        rpcBase = url.toASCIIString().replaceFirst("/+$", "") + "/api/v0/";
        tlsName = kubo.tlsConfigurationName();
        if (tlsName.isPresent() && !"https".equalsIgnoreCase(url.getScheme())) {
            throw new IllegalArgumentException("quarkus.ipfs.kubo.tls-configuration-name requires an HTTPS API URL");
        }
        var tls = tlsName.map(name -> tlsRegistry.get(name)
                .orElseThrow(() -> new IllegalArgumentException("Unknown Kubo TLS configuration: " + name)));
        currentTransport = createTransport(tls);
        transports.add(currentTransport);
    }

    private Transport createTransport(Optional<TlsConfiguration> configuration) {
        var blocks = HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER);
        var streams = new HttpClientOptions()
                .setConnectTimeout((int) Math.clamp(timeout.toMillis(), 1, Integer.MAX_VALUE))
                .setVerifyHost(true);
        // Pull cat bytes directly from the HTTP entity on the transfer worker. This avoids handing a paused
        // response through an event-loop queue while a closing HTTP/1.1 connection is still being drained.
        var downloads = PoolingHttpClientConnectionManagerBuilder.create()
                .setDefaultConnectionConfig(ConnectionConfig.custom()
                        .setConnectTimeout(Timeout.ofMilliseconds(Math.max(1, timeout.toMillis())))
                        .build());
        configuration.ifPresent(tls -> {
            String name = tlsName.orElseThrow();
            if (tls.isTrustAll() || !"HTTPS".equalsIgnoreCase(tls.getHostnameVerificationAlgorithm().orElse("HTTPS"))) {
                throw new IllegalArgumentException("Kubo TLS requires a trusted certificate and HTTPS hostname verification");
            }
            var trust = tls.getTrustStoreOptions();
            if (trust == null) {
                throw new IllegalArgumentException("Kubo TLS configuration requires a trust store: " + name);
            }
            try {
                var context = SSLContext.getInstance("TLS");
                context.init(null, trust.getTrustManagerFactory(vertx).getTrustManagers(), null);
                blocks.sslContext(context);
                streams.setTrustOptions(trust);
                downloads.setTlsSocketStrategy(new DefaultClientTlsStrategy(context));
            } catch (Exception failure) {
                throw new IllegalArgumentException("Cannot configure the Kubo TLS trust store: " + name, failure);
            }
        });
        var http = blocks.build();
        var downloadClient = HttpClients.custom()
                .setConnectionManager(downloads.build())
                .disableAutomaticRetries()
                .disableRedirectHandling()
                .disableContentCompression()
                .disableCookieManagement()
                .build();
        try {
            return new Transport(http, vertx.createHttpClient(streams), downloadClient);
        } catch (RuntimeException failure) {
            downloadClient.close(CloseMode.IMMEDIATE);
            http.shutdownNow();
            throw failure;
        }
    }

    synchronized void certificateUpdated(@Observes CertificateUpdatedEvent event) {
        if (currentTransport == null || tlsName.filter(event.name()::equals).isEmpty()) {
            return;
        }

        Transport replacement;
        try {
            replacement = createTransport(Optional.of(event.tlsConfiguration()));
        } catch (RuntimeException failure) {
            LOG.warn("Could not apply the updated Kubo TLS trust store. Keeping the previous configuration.", failure);
            return;
        }
        var previous = currentTransport;
        currentTransport = replacement;
        transports.add(replacement);
        closeIfRetired(previous);
    }

    private synchronized Transport acquireTransport() {
        if (currentTransport == null) {
            throw new IllegalStateException("Kubo client is closed");
        }
        currentTransport.active++;
        return currentTransport;
    }

    private synchronized void releaseTransport(Transport transport) {
        transport.active--;
        closeIfRetired(transport);
    }

    // Rotation stops assigning requests to the previous pool immediately. Close it after its last request finishes.
    private void closeIfRetired(Transport transport) {
        if (transport != currentTransport && transport.active == 0 && transports.remove(transport)) {
            transport.close();
        }
    }

    private static final class Transport {
        private final HttpClient blocks;
        private final io.vertx.core.http.HttpClient streams;
        private final CloseableHttpClient downloads;
        private int active;

        private Transport(HttpClient blocks, io.vertx.core.http.HttpClient streams, CloseableHttpClient downloads) {
            this.downloads = downloads;
            this.blocks = blocks;
            this.streams = streams;
        }

        private void close() {
            downloads.close(CloseMode.IMMEDIATE);
            streams.close();
            blocks.shutdownNow();
        }
    }

    /**
     * Fetch a raw block by CID with Kubo's {@code block/get} RPC.
     * Invalid CIDs fail with {@link IllegalArgumentException}, missing blocks with {@link NoSuchElementException},
     * and other HTTP errors with {@link KuboRequestException}.
     */
    public CompletableFuture<byte[]> getBlock(String cidString) {
        return metrics.record(KuboMetrics.Operation.BLOCK_GET, metrics.start(), fetchBlock(cidString));
    }

    private CompletableFuture<byte[]> fetchBlock(String cidString) {
        Cid cid;
        try {
            cid = Cid.decode(cidString);
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Invalid IPFS CID", failure));
        }
        return send("block/get?arg=" + URLEncoder.encode(cid.toString(), UTF_8), HttpResponse.BodyHandlers.ofByteArray(),
                reply -> readBlock(cid, reply), timeout);
    }

    /** A direct UnixFS directory entry in Kubo's listing order. */
    public record DirectoryEntry(String name, String cid) {
    }

    /**
     * List the direct entries of a UnixFS directory by CID. The returned list is immutable.
     * The Kubo token needs access to both {@code files/stat} and {@code ls}. The configured timeout covers both RPCs.
     * Cancellation aborts the current RPC and skips any remaining RPC.
     * An invalid CID or a non-directory fails with {@link IllegalArgumentException}, a missing CID with
     * {@link NoSuchElementException}, and other HTTP errors with {@link KuboRequestException}.
     * Malformed responses or listings larger than 1 MiB fail with {@link UncheckedIOException}.
     */
    public CompletableFuture<List<DirectoryEntry>> listDirectory(String cidString) {
        return metrics.record(KuboMetrics.Operation.LIST_DIRECTORY, metrics.start(), readDirectory(cidString));
    }

    private CompletableFuture<List<DirectoryEntry>> readDirectory(String cidString) {
        Cid cid;
        try {
            cid = Cid.decode(cidString);
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Invalid IPFS CID", failure));
        }
        // Kubo ls also lists raw DAG links for a file, so confirm the root type before interpreting its entries.
        String stat = "files/stat?arg=" + URLEncoder.encode("/ipfs/" + cid, UTF_8) + "&enc=json";
        String ls = "ls?arg=" + URLEncoder.encode(cid.toString(), UTF_8) + "&size=false&resolve-type=false&enc=json";
        return transfer(exchange -> {
            var metadata = exchange.request(stat,
                    request -> directoryResponse(request, "files/stat", cid, MAX_SMALL_RPC_RESPONSE_BYTES));
            if (!"directory".equals(jsonString(metadata, "Type"))) {
                throw new IllegalArgumentException("Expected a UnixFS directory");
            }
            return exchange.request(ls,
                    request -> directoryEntries(directoryResponse(request, "ls", cid, MAX_DIRECTORY_RESPONSE_BYTES)));
        });
    }

    private static JsonObject directoryResponse(HttpClientRequest request, String operation, Cid cid, int limit)
            throws IOException, InterruptedException {
        // Install the response handler before sending the request so even an immediate reply is captured.
        var response = request.response().map(http -> {
            int status = http.statusCode();
            var body = switch (status) {
                case 200 -> readRpcResponse(http, operation, limit, false);
                case 500 -> readRpcResponse(http, operation, MAX_SMALL_RPC_RESPONSE_BYTES, true);
                default -> Future.succeededFuture(Buffer.buffer());
            };
            return new RpcResponse(status, body);
        });
        await(request.end());
        var reply = await(response);
        if (reply.status() != 200) {
            if (reply.status() == 404 || reply.status() == 500
                    && await(reply.body()).toString(UTF_8).contains("ipld: could not find " + cid)) {
                throw new NoSuchElementException("IPFS directory not found: " + cid);
            }
            throw new KuboRequestException(operation, reply.status());
        }
        var body = await(reply.body());
        try {
            return JsonParser.parseString(body.toString(UTF_8)).getAsJsonObject();
        } catch (RuntimeException failure) {
            throw new IOException("Invalid Kubo " + operation + " response", failure);
        }
    }

    private static List<DirectoryEntry> directoryEntries(JsonObject listing) throws IOException {
        try {
            var objects = listing.getAsJsonArray("Objects");
            if (objects == null || objects.size() != 1) {
                throw new IOException("Expected one directory in the Kubo ls response");
            }
            var links = objects.get(0).getAsJsonObject().getAsJsonArray("Links");
            if (links == null) {
                throw new IOException("Missing links in the Kubo ls response");
            }
            var entries = new ArrayList<DirectoryEntry>(links.size());
            for (var link : links) {
                var entry = link.getAsJsonObject();
                entries.add(new DirectoryEntry(jsonString(entry, "Name"), Cid.decode(jsonString(entry, "Hash")).toString()));
            }
            return List.copyOf(entries);
        } catch (RuntimeException failure) {
            throw new IOException("Invalid Kubo ls response", failure);
        }
    }

    private static String jsonString(JsonObject object, String field) throws IOException {
        var value = object.get(field);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isEmpty()) {
            throw new IOException("Invalid " + field + " in the Kubo directory response");
        }
        return value.getAsString();
    }

    CompletableFuture<Boolean> checkReadiness() {
        Duration deadline = timeout.compareTo(READINESS_TIMEOUT) < 0 ? timeout : READINESS_TIMEOUT;
        return send("version", HttpResponse.BodyHandlers.discarding(), reply -> reply.statusCode() == 200, deadline);
    }

    private <B, T> CompletableFuture<T> send(String path, HttpResponse.BodyHandler<B> bodyHandler,
            Function<HttpResponse<B>, T> process, Duration deadline) {
        var transport = acquireTransport();
        CompletableFuture<HttpResponse<B>> response;
        try {
            response = transport.blocks.sendAsync(request(path), bodyHandler);
        } catch (RuntimeException failure) {
            releaseTransport(transport);
            throw failure;
        }
        var result = response.thenApply(process).orTimeout(deadline.toNanos(), TimeUnit.NANOSECONDS);
        result.whenComplete((value, failure) -> {
            if (failure instanceof TimeoutException || result.isCancelled()) {
                response.cancel(true);
            }
            releaseTransport(transport);
        });
        return result;
    }

    /**
     * Stream a UnixFS file by CID with Kubo's {@code cat} RPC and return the number of bytes written.
     * The caller owns the destination, including flushing and closing it. A failed or cancelled transfer can leave
     * partial data in the destination. The configured timeout covers the entire transfer.
     * On timeout or cancellation, the client releases the HTTP response and interrupts the transfer. A destination
     * write already in progress can finish after the future completes if the destination does not respond to interruption.
     * I/O errors, incomplete responses and Kubo stream errors fail with {@link UncheckedIOException}.
     * Success requires a complete HTTP response, the advertised number of bytes and no Kubo error trailer.
     */
    public CompletableFuture<Long> writeFile(String cidString, OutputStream output) {
        return metrics.record(KuboMetrics.Operation.CAT, metrics.start(), streamFile(cidString, output));
    }

    private CompletableFuture<Long> streamFile(String cidString, OutputStream output) {
        Objects.requireNonNull(output, "output");
        Cid cid;
        try {
            cid = Cid.decode(cidString);
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Invalid IPFS CID", failure));
        }

        return transfer(exchange -> exchange.download(cid, output));
    }

    /**
     * Import one UnixFS file through Kubo's {@code add} RPC and return its root CID as a string.
     * The request uses the embedded importer's layout: CIDv1, SHA-256, 256 KiB chunks, raw leaves,
     * a balanced DAG, and at most {@link DagService#MAX_FILE_LINKS} links per file node.
     * The same bytes therefore receive the same root CID from {@link DagService#addFile(java.io.InputStream)}.
     * Set {@code pin} to ask Kubo to retain the imported file during garbage collection.
     * The caller owns the source and must keep it open while the transfer reads it.
     * The configured timeout covers the entire upload and response. On timeout or cancellation, a source read
     * already in progress can finish later and Kubo may have stored data from the request.
     * HTTP status failures use {@link KuboRequestException}. I/O and Kubo stream errors use {@link UncheckedIOException}.
     */
    public CompletableFuture<String> addFile(InputStream input, boolean pin) {
        Objects.requireNonNull(input, "input");
        var phase = new AtomicReference<>(UploadPhase.WRITING);
        return metrics.record(KuboMetrics.Operation.ADD, metrics.start(),
                transfer(exchange -> exchange.request(addPath(pin),
                        request -> abortUpload(request, phase),
                        request -> uploadFile(input, request, exchange.result, phase))));
    }

    private enum UploadPhase {
        WRITING,
        ENDING,
        ABORTED
    }

    private static void abortUpload(HttpClientRequest request, AtomicReference<UploadPhase> phase) {
        UploadPhase previous = phase.getAndSet(UploadPhase.ABORTED);
        if (previous == UploadPhase.ABORTED) {
            return;
        }
        HttpVersion version = request.version();
        if (previous == UploadPhase.WRITING && (version == HttpVersion.HTTP_1_0 || version == HttpVersion.HTTP_1_1)) {
            // An early response can leave Vert.x with no response stream to reset. The connection
            // still belongs to this upload because its final write has not been submitted.
            LOG.debugf("Kubo paused upload connection close requested (nanoTime=%d, stream=%d)",
                    System.nanoTime(), request.streamId());
            request.connection().close();
        } else {
            resetRequest(request);
        }
    }

    private static void resetRequest(HttpClientRequest request) {
        if (!LOG.isDebugEnabled()) {
            request.reset();
            return;
        }
        long stream = request.streamId();
        LOG.debugf("Kubo request reset requested (nanoTime=%d, stream=%d)", System.nanoTime(), stream);
        request.reset().onComplete(outcome -> LOG.debugf(
                "Kubo request reset completed (nanoTime=%d, stream=%d, outcome=%s)",
                System.nanoTime(), stream,
                outcome.succeeded() ? "success" : outcome.cause().getClass().getSimpleName()));
    }

    @FunctionalInterface
    private interface StreamOperation<T> {
        T run(StreamExchange<T> exchange) throws IOException, InterruptedException;
    }

    @FunctionalInterface
    private interface RequestAction<T> {
        T run(HttpClientRequest request) throws IOException, InterruptedException;
    }

    private <T> CompletableFuture<T> transfer(StreamOperation<T> action) {
        var exchange = new StreamExchange<T>();
        var result = exchange.result.orTimeout(timeout.toNanos(), TimeUnit.NANOSECONDS);
        var worker = executor.submit(() -> {
            try {
                result.complete(action.run(exchange));
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                result.completeExceptionally(failure);
            } catch (IOException failure) {
                result.completeExceptionally(new UncheckedIOException(failure));
            } catch (RuntimeException failure) {
                result.completeExceptionally(failure);
            }
        });
        result.whenComplete((value, failure) -> {
            if (failure != null) {
                exchange.abort();
                if (failure instanceof TimeoutException || result.isCancelled()) {
                    worker.cancel(true);
                }
            }
        });
        return result;
    }

    private final class StreamExchange<T> {
        private final CompletableFuture<T> result = new CompletableFuture<>();
        private volatile Runnable abortRequest;

        private <R> R request(String path, RequestAction<R> action) throws IOException, InterruptedException {
            return request(path, KuboClient::resetRequest, action);
        }

        private <R> R request(String path, Consumer<HttpClientRequest> abort, RequestAction<R> action)
                throws IOException, InterruptedException {
            var options = new RequestOptions().setAbsoluteURI(rpcBase + path)
                    .setMethod(HttpMethod.POST).setFollowRedirects(false);
            bearerToken.ifPresent(token -> options.addHeader("Authorization", "Bearer " + token));
            var opened = new CompletableFuture<HttpClientRequest>();
            Runnable cancel = () -> opened.thenAccept(abort);
            abortRequest = cancel;
            checkActive(result);
            var transport = acquireTransport();
            try {
                var request = await(transport.streams.request(options).onSuccess(opened::complete));
                checkActive(result);
                return action.run(request);
            } catch (IOException | InterruptedException | RuntimeException failure) {
                cancel.run();
                throw failure;
            } finally {
                abortRequest = null;
                releaseTransport(transport);
            }
        }

        private long download(Cid cid, OutputStream output) throws IOException {
            var request = new HttpPost(rpcBase + "cat?arg=" + URLEncoder.encode(cid.toString(), UTF_8));
            bearerToken.ifPresent(token -> request.setHeader("Authorization", "Bearer " + token));
            abortRequest = request::cancel;
            checkActive(result);
            var transport = acquireTransport();
            try (var response = transport.downloads.executeOpen(null, request, null)) {
                try {
                    return copyFile(cid, output, response, result);
                } catch (IOException | RuntimeException failure) {
                    // Abort before closing the response so a failed destination does not drain the body.
                    request.cancel();
                    throw failure;
                }
            } finally {
                abortRequest = null;
                releaseTransport(transport);
            }
        }

        private void abort() {
            var cancel = abortRequest;
            if (cancel != null) {
                cancel.run();
            }
        }
    }

    /**
     * Keep these parameters aligned with {@link DagService}. Kubo config defaults are not stable across releases,
     * and CIDv1 alone does not force the chunker, hash, raw leaves, or link limit when the node config overrides them.
     */
    private static String addPath(boolean pin) {
        return "add?cid-version=1&hash=sha2-256&chunker=size-" + DagService.CHUNK_SIZE
                + "&raw-leaves=true&max-file-links=" + DagService.MAX_FILE_LINKS
                + "&trickle=false&pin=" + pin + "&progress=false&enc=json";
    }

    private HttpRequest request(String path) {
        var request = HttpRequest.newBuilder(URI.create(rpcBase + path)).POST(BodyPublishers.noBody());
        bearerToken.ifPresent(token -> request.header("Authorization", "Bearer " + token));
        return request.build();
    }

    private String uploadFile(InputStream input, HttpClientRequest request, CompletableFuture<String> result,
            AtomicReference<UploadPhase> phase)
            throws IOException, InterruptedException {
        String boundary = "quarkus-ipfs-" + UUID.randomUUID();
        String preamble = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"file\"\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n";
        request.setChunked(true).putHeader("Content-Type", "multipart/form-data; boundary=" + boundary);
        var response = request.response().compose(http -> {
            if (http.statusCode() != 200) {
                return Future.failedFuture(new KuboRequestException("add", http.statusCode()));
            }
            if (phase.get() != UploadPhase.ENDING) {
                return Future.failedFuture(new IOException("Kubo add returned before reading the entire file"));
            }
            return readRpcResponse(http, "add", MAX_SMALL_RPC_RESPONSE_BYTES, false);
        });
        response.onFailure(failure -> result.completeExceptionally(switch (failure) {
            case KuboRequestException status -> status;
            case IOException io -> new UncheckedIOException(io);
            default -> new UncheckedIOException(new IOException("Kubo HTTP exchange failed", failure));
        }));
        await(request.write(Buffer.buffer(preamble)));
        byte[] chunk = new byte[16 * 1024];
        for (;;) {
            checkActive(result);
            int count = input.read(chunk);
            checkActive(result);
            if (count == -1) {
                break;
            }
            await(request.write(Buffer.buffer().appendBytes(chunk, 0, count)));
        }
        if (!phase.compareAndSet(UploadPhase.WRITING, UploadPhase.ENDING)) {
            throw new IOException("Kubo upload was aborted before its final write");
        }
        await(request.end(Buffer.buffer("\r\n--" + boundary + "--\r\n")));

        return addedCid(await(response));
    }

    private static <T> T await(Future<T> future) throws IOException, InterruptedException {
        try {
            return future.toCompletionStage().toCompletableFuture().get();
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof KuboRequestException status) {
                throw status;
            }
            if (failure.getCause() instanceof IOException io) {
                throw io;
            }
            throw new IOException("Kubo HTTP exchange failed", failure.getCause());
        }
    }

    private static void checkActive(CompletableFuture<?> result) {
        if (result.isDone()) {
            throw new CancellationException();
        }
    }

    private static String addedCid(Buffer data) throws IOException {
        try {
            var reply = JsonParser.parseString(data.toString(UTF_8)).getAsJsonObject();
            var hash = reply.get("Hash");
            if (hash == null || !hash.isJsonPrimitive() || !hash.getAsJsonPrimitive().isString() || reply.has("Message")) {
                throw new IOException("Kubo add response did not contain a file CID");
            }
            return Cid.decode(hash.getAsString()).toString();
        } catch (RuntimeException failure) {
            throw new IOException("Invalid Kubo add response", failure);
        }
    }

    private static long copyFile(Cid cid, OutputStream output, ClassicHttpResponse reply, CompletableFuture<?> result)
            throws IOException {
        HttpEntity entity = reply.getEntity();
        InputStream input = entity == null ? InputStream.nullInputStream() : entity.getContent();
        int status = reply.getCode();
        if (status != 200) {
            if (status == 500 && new String(input.readNBytes(4096), UTF_8).contains("ipld: could not find " + cid)) {
                throw new NoSuchElementException("IPFS file not found: " + cid);
            }
            throw new KuboRequestException("cat", status);
        }

        // Kubo sends its expected file size separately from the HTTP framing for streamed responses.
        var length = reply.getFirstHeader("X-Content-Length");
        long size;
        try {
            size = length == null ? (entity == null ? -1 : entity.getContentLength()) : Long.parseLong(length.getValue());
        } catch (NumberFormatException failure) {
            throw new IOException("Kubo cat did not return a valid file size", failure);
        }
        if (size < 0) {
            throw new IOException("Kubo cat did not return a valid file size");
        }
        byte[] buffer = new byte[16 * 1024];
        long written = 0;
        while (true) {
            checkActive(result);
            int count;
            try {
                count = input.read(buffer);
            } catch (IOException failure) {
                throw new IOException("Kubo response ended prematurely", failure);
            }
            if (count < 0) {
                break;
            }
            checkActive(result);
            output.write(buffer, 0, count);
            written += count;
        }
        if (entity != null) {
            var trailers = entity.getTrailers();
            if (trailers != null
                    && trailers.get().stream().anyMatch(header -> "X-Stream-Error".equalsIgnoreCase(header.getName()))) {
                throw new StreamException("cat");
            }
        }
        if (written != size) {
            throw new IOException("Kubo cat returned " + written + " bytes, expected " + size);
        }
        return written;
    }

    private record RpcResponse(int status, Future<Buffer> body) {
    }

    // The response handlers own the bounded buffer. The worker sees it only upon completion.
    // Reading these small responses without pausing keeps the final HTTP frame in the same event sequence.
    private static Future<Buffer> readRpcResponse(HttpClientResponse http, String operation, int limit, boolean prefixOnly) {
        var body = Promise.<Buffer> promise();
        var data = Buffer.buffer();
        http.exceptionHandler(failure -> body.tryFail(new IOException("Kubo response ended prematurely", failure)));
        http.endHandler(ignored -> {
            if (!prefixOnly && http.trailers().contains("X-Stream-Error")) {
                body.tryFail(new StreamException(operation));
            } else {
                body.tryComplete(data);
            }
        });
        http.handler(chunk -> {
            if (body.future().isComplete()) {
                return;
            }
            int remaining = limit - data.length();
            if (chunk.length() > remaining && !prefixOnly) {
                body.tryFail(new IOException("Kubo " + operation + " response exceeded " + limit + " bytes"));
                return;
            }
            data.appendBuffer(chunk, 0, Math.min(chunk.length(), remaining));
            if (prefixOnly && data.length() == limit) {
                body.tryComplete(data);
            }
        });
        return body.future();
    }

    private static byte[] readBlock(Cid cid, HttpResponse<byte[]> reply) {
        if (reply.statusCode() == 200) {
            return reply.body();
        }
        if (reply.statusCode() == 500 && new String(reply.body(), UTF_8).contains("ipld: could not find " + cid)) {
            throw new NoSuchElementException("IPFS block not found: " + cid);
        }
        throw new KuboRequestException("block/get", reply.statusCode());
    }

    @PreDestroy
    synchronized void shutdown() {
        currentTransport = null;
        transports.forEach(Transport::close);
        transports.clear();
    }

    static final class StreamException extends IOException {
        private StreamException(String operation) {
            super("Kubo " + operation + " reported an error in X-Stream-Error");
        }
    }

    /** A Kubo RPC server returned an unsuccessful HTTP response. */
    public static final class KuboRequestException extends RuntimeException {
        private final int statusCode;

        private KuboRequestException(String operation, int statusCode) {
            super("Kubo " + operation + " returned HTTP " + statusCode);
            this.statusCode = statusCode;
        }

        public int statusCode() {
            return statusCode;
        }
    }
}
