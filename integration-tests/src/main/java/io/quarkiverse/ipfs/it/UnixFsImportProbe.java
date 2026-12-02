package io.quarkiverse.ipfs.it;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import jakarta.inject.Inject;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

import io.quarkiverse.ipfs.runtime.DagService;
import io.smallrye.common.annotation.Blocking;

/** Exercises cancellation on the public future inside the packaged application. */
@Path("/unixfs-import-probe")
public class UnixFsImportProbe {
    @Inject
    DagService dag;

    @POST
    @Blocking
    public void cancelPausedImport(@QueryParam("withSize") boolean withSize) throws InterruptedException {
        var input = new PausedInput();
        var result = withSize ? dag.addFileWithSize(input) : dag.addFile(input);
        try {
            if (!input.started.await(10, TimeUnit.SECONDS) || !result.cancel(true) || !result.isCancelled()) {
                throw new IllegalStateException("Expected to cancel an import during its first read");
            }
        } finally {
            input.release.countDown();
        }
        if (!input.returning.await(10, TimeUnit.SECONDS)
                || input.readAgain.await(1, TimeUnit.SECONDS) || input.closed) {
            throw new IllegalStateException("Cancelled import continued reading or took ownership of the input");
        }
    }

    private static final class PausedInput extends InputStream {
        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final CountDownLatch returning = new CountDownLatch(1);
        private final CountDownLatch readAgain = new CountDownLatch(1);
        private volatile boolean closed;

        @Override
        public byte[] readNBytes(int length) throws IOException {
            if (started.getCount() == 0) {
                readAgain.countDown();
                return new byte[0];
            }
            started.countDown();
            try {
                if (!release.await(10, TimeUnit.SECONDS)) {
                    throw new IOException("Timed out waiting to release the first read");
                }
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                throw new IOException("First read interrupted", failure);
            }
            returning.countDown();
            return new byte[length];
        }

        @Override
        public int read() {
            throw new AssertionError("Expected a chunk read");
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
