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
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import io.quarkiverse.ipfs.runtime.KuboClient;

@Singleton
class KuboRpcPolicyCheck implements KuboSmokeTest.RpcPolicyCheck {
    private static final String FILE_CID = "bafkreiaabc27q6hpnrclwsa5cnjgzv3uv6zbonq7avwsn6bm2ncdi5fbjq";
    private static final String DIRECTORY_CID = "bafybeiczsscdsbs7ffqz55asqdf3smv6klcw3gofszvwlyarci47bgf354";
    private static final int WAIT_SECONDS = 3;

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
            verifyPausedUpload(server, peers, true);
            verifyPausedUpload(server, peers, false);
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
            await(bodySent);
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
            readRequest(input, rpc);
            if (rpc == Rpc.ADD) {
                while (readUploadChunk(input)) {
                    // Read the multipart body before reporting an upload result.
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

    private void verifyPausedUpload(ServerSocket server, ExecutorService peers, boolean cancel) throws Exception {
        var paused = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var peer = peers.submit(() -> {
            try (var socket = server.accept()) {
                socket.setSoTimeout(WAIT_SECONDS * 1000);
                var input = new BufferedInputStream(socket.getInputStream());
                readRequest(input, Rpc.ADD);
                if (!readUploadChunk(input)) {
                    throw new AssertionError("Expected a multipart preamble");
                }
                await(paused);
                if (!cancel) {
                    write(socket.getOutputStream(), "HTTP/1.1 413 Payload Too Large\r\nContent-Length: 0\r\n\r\n");
                }
                expectClosed(input);
            }
            return null;
        });
        var source = new InputStream() {
            @Override
            public int read() throws IOException {
                paused.countDown();
                try {
                    await(resume);
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Upload interrupted", failure);
                }
                return -1;
            }
        };
        var result = kubo.addFile(source, false);
        try {
            await(paused);
            if (cancel) {
                if (!result.cancel(true)) {
                    throw new AssertionError("Could not cancel the paused upload");
                }
            } else {
                try {
                    result.get(WAIT_SECONDS, TimeUnit.SECONDS);
                    throw new AssertionError("The early rejection did not reach the caller");
                } catch (ExecutionException failure) {
                    if (!(failure.getCause() instanceof KuboClient.KuboRequestException status)
                            || status.statusCode() != 413) {
                        throw failure;
                    }
                }
            }
            peer.get(WAIT_SECONDS, TimeUnit.SECONDS);
            System.out.printf("Kubo add closed while the source was paused (%s).%n", cancel ? "cancel" : "HTTP 413");
        } finally {
            resume.countDown();
            result.cancel(true);
        }
    }

    private static void readRequest(InputStream input, Rpc rpc) throws IOException {
        if (!line(input).startsWith("POST " + rpc.path)) {
            throw new IOException("Unexpected RPC. Expected " + rpc);
        }
        boolean authenticated = false;
        for (String header; !(header = line(input)).isEmpty();) {
            authenticated |= header.equalsIgnoreCase("Authorization: Bearer central-consumer-test");
        }
        if (!authenticated) {
            throw new IOException("Missing fixture authorization");
        }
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
