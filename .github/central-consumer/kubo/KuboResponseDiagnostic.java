package org.acme;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.StringJoiner;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import io.quarkiverse.ipfs.runtime.KuboClient;

@Singleton
class KuboResponseDiagnostic implements KuboSmokeTest.ResponseDiagnostic {
    private static final String CID = "bafkreiaabc27q6hpnrclwsa5cnjgzv3uv6zbonq7avwsn6bm2ncdi5fbjq";
    private static final Path COORDINATION = Path.of("/diagnostic");
    private static final byte[] PAYLOAD = ("0123456789abcdef".repeat(1024)).getBytes(StandardCharsets.US_ASCII);

    @Inject
    KuboClient kubo;

    @Override
    public void verify() throws Exception {
        String outcome = System.getenv("KUBO_TEST_WIRE_OUTCOME");
        String rotation = System.getenv("KUBO_TEST_DIAGNOSTIC_ROTATION");
        var paused = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var received = new ByteArrayOutputStream();
        var transfer = kubo.writeFile(CID, new OutputStream() {
            @Override
            public void write(int value) {
                throw new UnsupportedOperationException("Expected a streamed buffer");
            }

            @Override
            public void write(byte[] bytes, int offset, int length) throws IOException {
                if (paused.getCount() != 0) {
                    paused.countDown();
                    try {
                        if (!resume.await(50, TimeUnit.SECONDS)) {
                            throw new IOException("Timed out waiting for the diagnostic controller");
                        }
                    } catch (InterruptedException failure) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Diagnostic interrupted", failure);
                    }
                }
                received.write(bytes, offset, length);
            }
        });

        try {
            if (!paused.await(15, TimeUnit.SECONDS) || transfer.isDone()) {
                throw new IllegalStateException("The response did not pause during the first write");
            }
            Files.createFile(COORDINATION.resolve("paused"));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(40);
            while (Files.notExists(COORDINATION.resolve("wire-closed"))) {
                if (System.nanoTime() >= deadline) {
                    throw new IllegalStateException("The fixture did not record the wire outcome");
                }
                Thread.sleep(25);
            }
        } finally {
            resume.countDown();
        }

        Long written = null;
        Throwable failure = null;
        try {
            written = transfer.get(10, TimeUnit.SECONDS);
        } catch (ExecutionException result) {
            failure = result.getCause();
        }
        byte[] actual = received.toByteArray();
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(actual));
        System.out.printf("Kubo response diagnostic rotation=%s wire=%s bytes=%d sha256=%s result=%s%n",
                rotation, outcome, actual.length, digest, written == null ? failureChain(failure) : written);
        switch (outcome) {
            case "complete" -> {
                if (written == null || written != PAYLOAD.length || !Arrays.equals(actual, PAYLOAD)) {
                    throw new IllegalStateException("A complete response must preserve all bytes", failure);
                }
            }
            case "short-body" -> {
                verifyFailure(failure, "Kubo cat returned");
                if (actual.length != PAYLOAD.length / 2 || !Arrays.equals(actual, Arrays.copyOf(PAYLOAD, actual.length))) {
                    throw new IllegalStateException("The short response did not deliver the expected prefix");
                }
            }
            case "missing-end" -> {
                verifyFailure(failure, "Kubo response ended prematurely");
                if (!Arrays.equals(actual, PAYLOAD)) {
                    throw new IllegalStateException("The missing terminal chunk case must deliver all payload bytes");
                }
            }
            case "error-trailer" -> {
                verifyFailure(failure, "X-Stream-Error");
                if (!Arrays.equals(actual, PAYLOAD)) {
                    throw new IllegalStateException("The late trailer case must deliver all payload bytes");
                }
            }
            default -> throw new IllegalStateException("Unknown wire outcome " + outcome);
        }
    }

    private static String failureChain(Throwable failure) {
        var chain = new StringJoiner(" -> ");
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            chain.add(cause.toString());
        }
        return chain.toString();
    }

    private static void verifyFailure(Throwable failure, String expectedMessage) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause.getMessage() != null && cause.getMessage().contains(expectedMessage)) {
                return;
            }
        }
        throw new IllegalStateException("Expected Kubo failure containing " + expectedMessage, failure);
    }
}
