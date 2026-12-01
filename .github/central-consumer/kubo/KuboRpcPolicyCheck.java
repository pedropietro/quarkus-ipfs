package org.acme;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.Comparator;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import io.quarkiverse.ipfs.runtime.KuboClient;

@Singleton
class KuboRpcPolicyCheck implements KuboSmokeTest.RpcPolicyCheck {
    private static final String FILE_CID = "bafkreiaabc27q6hpnrclwsa5cnjgzv3uv6zbonq7avwsn6bm2ncdi5fbjq";
    private static final String DIRECTORY_CID = "bafybeiczsscdsbs7ffqz55asqdf3smv6klcw3gofszvwlyarci47bgf354";
    private static final int WAIT_SECONDS = 3;
    private static final int PAUSED_UPLOAD_ROUNDS = 20;

    private enum Rpc {
        ADD("add", "{\"Hash\":\"" + FILE_CID + "\"}", 4096),
        STAT("files/stat", "{\"Type\":\"directory\"}", 4096),
        LS("ls", "{\"Objects\":[{\"Links\":[]}]}", 1024 * 1024);

        final String path;
        final String json;
        final int limit;

        Rpc(String path, String json, int limit) {
            this.path = "/api/v0/" + path + "?";
            this.json = json;
            this.limit = limit;
        }
    }

    private enum Wire {
        EXACT_LIMIT, SHORT_CHUNK, MISSING_END, ERROR_TRAILER, OVER_LIMIT, CANCEL
    }

    @Inject
    KuboClient kubo;

    @Override
    public void verify() throws Exception {
        try (var server = new ServerSocket(19080, 4, InetAddress.getByName("127.0.0.1"));
                var peers = Executors.newSingleThreadExecutor()) {
            server.setSoTimeout(WAIT_SECONDS * 1000);
            for (var rpc : Rpc.values()) {
                for (var wire : Wire.values()) {
                    verifyResponse(server, peers, rpc, wire);
                }
            }
        }
    }

    private void verifyResponse(ServerSocket server, ExecutorService peers, Rpc rpc, Wire wire) throws Exception {
        var bodySent = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        var peer = peers.submit(() -> {
            if (rpc == Rpc.LS) {
                respond(server, Rpc.STAT, Wire.EXACT_LIMIT, null, null);
            }
            respond(server, rpc, wire, bodySent, finish);
            if (rpc == Rpc.STAT && wire == Wire.EXACT_LIMIT) {
                respond(server, Rpc.LS, Wire.EXACT_LIMIT, null, null);
            }
            return null;
        });

        CompletableFuture<?> result = rpc == Rpc.ADD
                ? kubo.addFile(new ByteArrayInputStream(new byte[] { 1 }), false)
                : kubo.listDirectory(DIRECTORY_CID);
        try {
            try {
                await(bodySent);
            } catch (IOException timeout) {
                if (peer.isDone()) {
                    peer.get();
                }
                throw timeout;
            }
            switch (wire) {
                case EXACT_LIMIT -> {
                    if (result.isDone()) {
                        throw new AssertionError("The client completed before the HTTP end for " + rpc);
                    }
                    finish.countDown();
                    Object expected = rpc == Rpc.ADD ? FILE_CID : List.of();
                    if (!expected.equals(result.get(WAIT_SECONDS, TimeUnit.SECONDS))) {
                        throw new AssertionError("Unexpected success payload for " + rpc);
                    }
                }
                case SHORT_CHUNK, MISSING_END -> expectFailure(result, "Kubo response ended prematurely");
                case ERROR_TRAILER -> expectFailure(result, "X-Stream-Error");
                case OVER_LIMIT -> expectFailure(result, "response exceeded " + rpc.limit + " bytes");
                case CANCEL -> {
                    if (!result.cancel(true) || !result.isCancelled()) {
                        throw new AssertionError("Cancellation did not take effect for " + rpc);
                    }
                }
            }
            peer.get(WAIT_SECONDS, TimeUnit.SECONDS);
            System.out.printf("Kubo RPC completion verified %s %s.%n", rpc, wire);
        } finally {
            finish.countDown();
            result.cancel(true);
        }
    }

    private static void respond(ServerSocket server, Rpc rpc, Wire wire, CountDownLatch bodySent, CountDownLatch finish)
            throws Exception {
        try (var socket = server.accept()) {
            socket.setSoTimeout(WAIT_SECONDS * 1000);
            var input = new BufferedInputStream(socket.getInputStream());
            var request = readRequest(input, rpc.path);
            if (rpc == Rpc.ADD) {
                if (request.contentLength() >= 0) {
                    input.skipNBytes(request.contentLength());
                } else {
                    while (readUploadChunk(input)) {
                        // Read the multipart body before reporting an upload result.
                    }
                }
            }
            var output = socket.getOutputStream();
            write(output, "HTTP/1.1 200 OK\r\nConnection: close\r\nTransfer-Encoding: chunked\r\n"
                    + "Trailer: X-Stream-Error\r\n\r\n");
            String body = switch (wire) {
                case EXACT_LIMIT -> padded(rpc, rpc.limit);
                case OVER_LIMIT -> padded(rpc, rpc.limit + 1);
                default -> rpc.json;
            };
            boolean shortChunk = wire == Wire.SHORT_CHUNK;
            write(output, Integer.toHexString(body.length() + (shortChunk ? 1 : 0))
                    + "\r\n" + body + (shortChunk ? "" : "\r\n"));
            if (bodySent != null) {
                bodySent.countDown();
            }

            switch (wire) {
                case EXACT_LIMIT -> {
                    if (finish != null) {
                        await(finish);
                    }
                    write(output, "0\r\n\r\n");
                }
                case ERROR_TRAILER -> write(output, "0\r\nX-Stream-Error: fixture late error\r\n\r\n");
                case OVER_LIMIT, CANCEL -> expectClosed(input);
                case SHORT_CHUNK, MISSING_END -> {
                    // Close with no valid HTTP ending even though the JSON alone would parse.
                }
            }
        }
    }

    private enum UploadEnd {
        REJECT, CANCEL, REJECT_CONNECTION_CLOSE
    }

    @Override
    public void verifyPausedUploads(boolean https, boolean nginx) throws Exception {
        int rounds = https ? 1 : PAUSED_UPLOAD_ROUNDS;
        var cases = https || nginx ? List.of(UploadEnd.REJECT, UploadEnd.CANCEL) : List.of(UploadEnd.values());
        String protocol = nginx ? "nginx-https" : https ? "https" : "http";
        int failed = 0;
        InetAddress bind = InetAddress.getByName(nginx ? "0.0.0.0" : "127.0.0.1");
        try (var probe = nginx ? new UploadProxyProbe(System.getenv("KUBO_TEST_NGINX_HOST")) : null;
                var server = https ? openTlsServer() : new ServerSocket(19080, 4, bind);
                var peers = Executors.newVirtualThreadPerTaskExecutor()) {
            server.setSoTimeout(WAIT_SECONDS * 1000);
            for (var end : cases) {
                int passed = 0;
                for (int round = 1; round <= rounds; round++) {
                    var trace = new UploadTrace();
                    String outcome = "pass";
                    try {
                        verifyPausedUpload(server, peers, end, trace, probe);
                        passed++;
                    } catch (Exception | AssertionError failure) {
                        Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
                        outcome = "fail (" + cause + ")";
                    } finally {
                        trace.print(end, round, outcome);
                    }
                }
                System.out.printf("Kubo paused upload summary case=%s passed=%d/%d protocol=%s%n", end, passed, rounds, protocol);
                failed += rounds - passed;
            }
        }
        if (failed != 0) {
            throw new AssertionError("Paused upload diagnostic found " + failed + " failed rounds");
        }
    }

    private static ServerSocket openTlsServer() throws Exception {
        char[] password = "upload-fixture".toCharArray();
        var keyStore = KeyStore.getInstance("PKCS12");
        try (var keys = Files.newInputStream(Path.of(System.getenv("KUBO_TEST_UPLOAD_KEYSTORE")))) {
            keyStore.load(keys, password);
        }
        var managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        managers.init(keyStore, password);
        var context = SSLContext.getInstance("TLS");
        context.init(managers.getKeyManagers(), null, null);
        return context.getServerSocketFactory().createServerSocket(19080, 4, InetAddress.getByName("127.0.0.1"));
    }


    private void verifyPausedUpload(ServerSocket server, ExecutorService peers, UploadEnd end, UploadTrace trace,
            UploadProxyProbe probe)
            throws Exception {
        var preambleSeen = new CountDownLatch(1);
        var proxyPort = new CompletableFuture<Integer>();
        var abort = new CountDownLatch(1);
        var releasePeer = new CountDownLatch(1);
        var catTail = new CountDownLatch(1);
        var source = new PausedSource(trace);
        var peer = peers.submit(() -> {
            try (var socket = server.accept()) {
                socket.setSoTimeout(WAIT_SECONDS * 1000);
                var input = new BufferedInputStream(socket.getInputStream());
                proxyPort.complete(readRequest(input, Rpc.ADD.path).proxyPort());
                if (!readUploadChunk(input)) {
                    throw new AssertionError("Expected a multipart preamble");
                }
                trace.mark("preamble-received");
                preambleSeen.countDown();
                await(source.paused);
                await(abort);
                if (end != UploadEnd.CANCEL) {
                    String connection = end == UploadEnd.REJECT_CONNECTION_CLOSE ? "Connection: close\r\n" : "";
                    trace.mark("http-413-writing");
                    write(socket.getOutputStream(), "HTTP/1.1 413 Payload Too Large\r\nContent-Length: 0\r\n"
                            + connection + "\r\n");
                    trace.mark("http-413-flushed");
                }
                if (probe != null) {
                    await(releasePeer);
                    return null;
                }
                trace.mark("peer-awaiting-close");
                try {
                    if (input.read() != -1) {
                        trace.mark("unexpected-upload-byte");
                        throw new IOException("The peer received upload bytes after the preamble");
                    }
                    trace.mark("peer-eof");
                } catch (SocketTimeoutException timeout) {
                    trace.mark("peer-close-timeout");
                    throw timeout;
                } catch (SocketException reset) {
                    trace.mark("peer-socket-error-" + reset.getClass().getSimpleName());
                }
            }
            return null;
        });
        trace.mark("upload-starting");
        var result = kubo.addFile(source, false);
        try {
            await(preambleSeen);
            await(source.paused);
            var concurrent = probe == null ? null : startConcurrentDownload(server, peers, catTail, trace);
            abort.countDown();
            if (end == UploadEnd.CANCEL) {
                trace.mark("caller-cancel-requested");
                if (!result.cancel(true) || !result.isCancelled()) {
                    throw new AssertionError("Could not cancel the paused upload");
                }
                trace.mark("caller-observed-cancellation");
            } else {
                try {
                    result.get(WAIT_SECONDS, TimeUnit.SECONDS);
                    throw new AssertionError("The early rejection did not reach the caller");
                } catch (ExecutionException failure) {
                    if (!(failure.getCause() instanceof KuboClient.KuboRequestException status)
                            || status.statusCode() != 413) {
                        throw failure;
                    }
                    trace.mark("caller-observed-http-413");
                }
            }
            if (probe != null) {
                probe.clientClosed(proxyPort.get(WAIT_SECONDS, TimeUnit.SECONDS)).get(WAIT_SECONDS, TimeUnit.SECONDS);
                trace.mark("client-facing-closed");
                releasePeer.countDown();
                catTail.countDown();
                concurrent.verify();
                trace.mark("concurrent-sha256-verified");
            }
            // Allow the peer's own read timeout to surface before the collector gives up.
            peer.get(WAIT_SECONDS + 2, TimeUnit.SECONDS);
            // The aborted request must not prevent further work while its caller still holds the source.
            verifyResponse(server, peers, Rpc.ADD, Wire.EXACT_LIMIT);
            trace.mark("next-upload-succeeded");
        } finally {
            abort.countDown();
            releasePeer.countDown();
            catTail.countDown();
            trace.mark("source-release");
            source.resume.countDown();
            result.cancel(true);
            if (source.paused.getCount() == 0) {
                await(source.exited);
            }
        }
    }

    private ConcurrentDownload startConcurrentDownload(ServerSocket server, ExecutorService peers, CountDownLatch tail,
            UploadTrace trace) throws Exception {
        byte[] bytes = new byte[128 * 1024];
        Arrays.fill(bytes, (byte) 0x5a);
        var upstream = peers.submit(() -> {
            try (var socket = server.accept()) {
                socket.setSoTimeout(WAIT_SECONDS * 1000);
                readRequest(socket.getInputStream(), "/api/v0/cat?");
                var output = socket.getOutputStream();
                write(output, "HTTP/1.1 200 OK\r\nContent-Length: " + bytes.length + "\r\nX-Content-Length: "
                        + bytes.length + "\r\n\r\n");
                output.write(bytes, 0, 4096);
                output.flush();
                await(tail);
                output.write(bytes, 4096, bytes.length - 4096);
                output.flush();
            }
            return null;
        });
        var firstBytes = new CountDownLatch(1);
        var actual = MessageDigest.getInstance("SHA-256");
        var destination = new DigestOutputStream(OutputStream.nullOutputStream(), actual) {
            @Override
            public void write(byte[] buffer, int offset, int length) throws IOException {
                super.write(buffer, offset, length);
                firstBytes.countDown();
            }
        };
        var result = kubo.writeFile(FILE_CID, destination);
        await(firstBytes);
        trace.mark("concurrent-first-bytes");
        return new ConcurrentDownload(result, upstream, actual, MessageDigest.getInstance("SHA-256").digest(bytes),
                bytes.length);
    }

    private record ConcurrentDownload(CompletableFuture<Long> result, java.util.concurrent.Future<?> upstream,
            MessageDigest digest, byte[] expected, int size) {

        void verify() throws Exception {
            if (result.get(WAIT_SECONDS, TimeUnit.SECONDS) != size || !Arrays.equals(expected, digest.digest())) {
                throw new IOException("Concurrent download size or SHA-256 changed");
            }
            upstream.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
    }


    private static final class PausedSource extends InputStream {
        private final UploadTrace trace;
        private final CountDownLatch paused = new CountDownLatch(1);
        private final CountDownLatch resume = new CountDownLatch(1);
        private final CountDownLatch exited = new CountDownLatch(1);

        PausedSource(UploadTrace trace) {
            this.trace = trace;
        }

        @Override
        public int read() {
            trace.mark("source-read-paused");
            paused.countDown();
            boolean interrupted = false;
            try {
                for (;;) {
                    try {
                        resume.await();
                        return -1;
                    } catch (InterruptedException failure) {
                        interrupted = true;
                        trace.mark("source-interrupted");
                    }
                }
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
                trace.mark("source-read-exited");
                exited.countDown();
            }
        }
    }

    private record UploadEvent(long nanos, String name) {
    }

    private static final class UploadTrace {
        private final ConcurrentLinkedQueue<UploadEvent> events = new ConcurrentLinkedQueue<>();

        void mark(String name) {
            events.add(new UploadEvent(System.nanoTime(), name));
        }

        void print(UploadEnd end, int round, String outcome) {
            System.out.printf("Kubo paused upload case=%s round=%d outcome=%s events=%s%n", end, round, outcome,
                    events.stream().sorted(Comparator.comparingLong(UploadEvent::nanos))
                            .map(event -> event.name() + "@" + event.nanos())
                            .toList());
        }
    }


    private record RequestFraming(int proxyPort, long contentLength) {
    }

    private static RequestFraming readRequest(InputStream input, String path) throws IOException {
        if (!line(input).startsWith("POST " + path)) {
            throw new IOException("Unexpected RPC. Expected " + path);
        }
        boolean authenticated = false;
        int proxyPort = -1;
        long contentLength = -1;
        String lengthHeader = "Content-Length:";
        String portHeader = "X-Fixture-Frontend-Port:";
        for (String header; !(header = line(input)).isEmpty();) {
            authenticated |= header.equalsIgnoreCase("Authorization: Bearer central-consumer-test");
            if (header.regionMatches(true, 0, portHeader, 0, portHeader.length())) {
                proxyPort = Integer.parseInt(header.substring(portHeader.length()).trim());
            } else if (header.regionMatches(true, 0, lengthHeader, 0, lengthHeader.length())) {
                contentLength = Long.parseLong(header.substring(lengthHeader.length()).trim());
            }
        }
        if (!authenticated) {
            throw new IOException("Missing fixture authorization");
        }
        return new RequestFraming(proxyPort, contentLength);
    }

    private static boolean readUploadChunk(InputStream input) throws IOException {
        int size = Integer.parseInt(line(input), 16);
        if (input.readNBytes(size).length != size || !line(input).isEmpty()) {
            throw new EOFException("Incomplete upload chunk");
        }
        return size != 0;
    }

    private static String line(InputStream input) throws IOException {
        var bytes = new ByteArrayOutputStream();
        for (int value; (value = input.read()) != -1 && bytes.size() < 8192;) {
            if (value == '\r' && input.read() == '\n') {
                return bytes.toString(StandardCharsets.US_ASCII);
            }
            bytes.write(value);
        }
        throw new EOFException("Incomplete HTTP line");
    }

    private static void write(OutputStream output, String data) throws IOException {
        output.write(data.getBytes(StandardCharsets.US_ASCII));
        output.flush();
    }

    private static String padded(Rpc rpc, int size) {
        return rpc.json + " ".repeat(size - rpc.json.length());
    }

    private static void expectClosed(InputStream input) throws IOException {
        try {
            if (input.read() != -1) {
                throw new IOException("Expected the client to close the active HTTP request");
            }
        } catch (SocketException closed) {
            // Reset is also an acceptable way to abort the HTTP/1.1 connection.
        }
    }

    private static void await(CountDownLatch latch) throws InterruptedException, IOException {
        if (!latch.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
            throw new IOException("Timed out coordinating the RPC fixture");
        }
    }

    private static void expectFailure(CompletableFuture<?> result, String expected) throws Exception {
        try {
            result.get(WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof UncheckedIOException io
                    && io.getCause().getMessage().contains(expected)) {
                return;
            }
            throw failure;
        }
        throw new AssertionError("Expected " + expected);
    }
}
