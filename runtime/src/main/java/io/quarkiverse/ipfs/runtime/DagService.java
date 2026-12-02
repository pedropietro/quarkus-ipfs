package io.quarkiverse.ipfs.runtime;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiFunction;
import java.util.function.Function;

import jakarta.inject.Inject;

import org.apache.commons.codec.digest.MurmurHash3;
import org.eclipse.microprofile.context.ManagedExecutor;
import org.eclipse.microprofile.context.ThreadContext;

import com.google.protobuf.ByteString;

import io.ipfs.cid.Cid;
import io.quarkiverse.ipfs.runtime.UnixFs.FileLink;
import io.quarkiverse.ipfs.runtime.UnixFs.HamtLink;
import io.quarkiverse.ipfs.runtime.UnixFs.Link;
import io.quarkiverse.ipfs.runtime.config.IpfsRuntimeConfig;
import io.smallrye.context.api.ManagedExecutorConfig;
import io.smallrye.context.api.NamedInstance;

/** File and directory operations over raw and UnixFS DAG-PB blocks. */
public class DagService {

    static final int CHUNK_SIZE = 256 * 1024;
    static final int MAX_FILE_LINKS = 174;
    private static final int DEFAULT_HAMT_FANOUT = 256;
    private static final HexFormat HAMT_PREFIX = HexFormat.of().withUpperCase();

    @Inject
    BlockService blockService;

    @Inject
    IpfsRuntimeConfig config;

    @Inject
    @ManagedExecutorConfig(cleared = ThreadContext.TRANSACTION)
    @NamedInstance(IpfsExecutors.NAME)
    ManagedExecutor executor;

    /**
     * Store a file and return its root CID.
     * The CID addresses the bytes only. A file name is not part of the UnixFS file node;
     * link the returned CID from {@link #makeDirectory(Map)} when the name must be stored.
     * Single-chunk files use the raw codec. Larger files use UnixFS nodes with at most 174 ordered links per node.
     * The caller owns the input stream.
     */
    public CompletableFuture<String> addFile(InputStream data) {
        return importFile(data, root -> root.cid().toString());
    }

    /**
     * Store a file and return its root CID and cumulative DAG size in bytes.
     * The result can be used directly as an entry in {@link #makeHamtDirectory(Map)}.
     * The caller owns the input stream. Cancellation stops scheduling further chunk reads.
     *
     * @see #addFile(InputStream)
     */
    public CompletableFuture<DirectoryLink> addFileWithSize(InputStream data) {
        return importFile(data, root -> new DirectoryLink(root.cid().toString(), root.dagSize()));
    }

    private <T> CompletableFuture<T> importFile(InputStream data, Function<FileLink, T> resultMapper) {
        Objects.requireNonNull(data, "data");
        var importer = new FileImport<>(data, resultMapper);
        importer.readNext();
        return importer.result;
    }

    /**
     * Store a file and return its root CID.
     *
     * @param name ignored. The CID addresses {@code data} only, so a different name cannot change it.
     * @param data file bytes. The caller owns the stream.
     * @deprecated Use {@link #addFile(InputStream)}. To publish the file under a name, link the CID from
     *             {@link #makeDirectory(Map)}.
     */
    @Deprecated
    public CompletableFuture<String> addFile(String name, InputStream data) {
        return addFile(data);
    }

    /** Read a raw or DAG-PB UnixFS file into memory. */
    public CompletableFuture<byte[]> getFile(String cidString) {
        var output = new ByteArrayOutputStream();
        return writeFile(cidString, output).thenApply(ignored -> output.toByteArray());
    }

    /**
     * Write a raw or DAG-PB UnixFS file to the caller's stream and return the number of bytes written.
     * Blocks are read and written in file order using the managed executor.
     * The caller keeps the stream open until completion and owns flushing and closing it.
     * On failure, including an {@link UncheckedIOException} from the stream, the output may contain partial data.
     */
    public CompletableFuture<Long> writeFile(String cidString, OutputStream output) {
        return CompletableFuture.completedFuture(cidString)
                .thenCompose(cid -> appendFile(Cid.decode(cid), Objects.requireNonNull(output)));
    }

    /** Store a directory whose entries link names to existing CIDs. */
    public CompletableFuture<String> makeDirectory(Map<String, String> entries) {
        return CompletableFuture.supplyAsync(() -> UnixFs.encodeDirectory(entries), executor)
                .thenCompose(data -> blockService.put(data, Cid.Codec.DagProtobuf))
                .thenApply(Cid::toString);
    }

    /**
     * Store a UnixFS HAMT directory with fanout 256, including when the map is empty.
     *
     * @see #makeHamtDirectory(Map, int)
     */
    public CompletableFuture<String> makeHamtDirectory(Map<String, DirectoryLink> entries) {
        return makeHamtDirectory(entries, DEFAULT_HAMT_FANOUT);
    }

    /**
     * Store a UnixFS HAMT directory and return its CID after all shards are stored.
     * The writer uses the caller-supplied cumulative size of each target, without fetching target blocks.
     * Invalid entries, exhausted hash bits, size overflow and storage failures fail the future.
     * Blocks already written may remain available by CID if the operation fails.
     *
     * @param entries exact UnixFS names mapped to target CIDs and cumulative DAG sizes in bytes
     * @param fanout power of two from 8 through 1024, shared by all shards
     */
    public CompletableFuture<String> makeHamtDirectory(Map<String, DirectoryLink> entries, int fanout) {
        return makeHamtDirectoryWithSize(entries, fanout).thenApply(DirectoryLink::cid);
    }

    /**
     * Store a UnixFS HAMT directory with fanout 256 and return its root CID and cumulative DAG size.
     *
     * @see #makeHamtDirectoryWithSize(Map, int)
     */
    public CompletableFuture<DirectoryLink> makeHamtDirectoryWithSize(Map<String, DirectoryLink> entries) {
        return makeHamtDirectoryWithSize(entries, DEFAULT_HAMT_FANOUT);
    }

    /**
     * Store a UnixFS HAMT directory with the given fanout and return a link suitable for a parent directory.
     * The size includes the root and the cumulative sizes of its links, counting each occurrence of a repeated CID.
     *
     * @param entries exact UnixFS names mapped to target CIDs and cumulative DAG sizes in bytes
     * @param fanout power of two from 8 through 1024, shared by all shards
     * @see #makeHamtDirectory(Map, int)
     */
    public CompletableFuture<DirectoryLink> makeHamtDirectoryWithSize(Map<String, DirectoryLink> entries, int fanout) {
        return CompletableFuture.completedFuture(entries)
                .thenApply(LinkedHashMap::new)
                .thenApplyAsync(snapshot -> {
                    if (!UnixFs.validHamtFanout(fanout)) {
                        throw new IllegalArgumentException("UnixFS HAMT fanout must be a power of two from 8 to 1024");
                    }
                    return snapshot.entrySet().stream().map(DagService::hamtEntry).toList();
                }, executor)
                .thenCompose(input -> storeHamtShard(input, fanout, Long.SIZE))
                .thenApply(root -> new DirectoryLink(root.cid().toString(), root.totalSize()));
    }

    /** A UnixFS link target and the cumulative size of its DAG, including serialized blocks. */
    public record DirectoryLink(String cid, long tsize) {
    }

    private static HamtEntry hamtEntry(Map.Entry<String, DirectoryLink> entry) {
        String name = entry.getKey();
        if (!UnixFs.validEntryName(name)) {
            throw new IllegalArgumentException("Invalid UnixFS directory entry name");
        }
        DirectoryLink target = entry.getValue();
        if (target == null || target.cid() == null || target.tsize() < 0) {
            throw new IllegalArgumentException("UnixFS HAMT links require a CID and nonnegative Tsize");
        }
        return new HamtEntry(name, BlockService.decode(target.cid()), target.tsize(), hashName(name));
    }

    private CompletableFuture<Link> storeHamtShard(List<HamtEntry> entries, int fanout, int hashBits) {
        int remaining = remainingHashBits(fanout, hashBits);
        int prefixWidth = Integer.toHexString(fanout - 1).length();
        var buckets = new TreeMap<Integer, List<HamtEntry>>();
        for (HamtEntry entry : entries) {
            buckets.computeIfAbsent(hamtBucket(entry.hash(), remaining, fanout), ignored -> new ArrayList<>()).add(entry);
        }

        var links = new ArrayList<Link>(buckets.size());
        var ready = CompletableFuture.<Void> completedFuture(null);
        for (var bucket : buckets.entrySet()) {
            String prefix = HAMT_PREFIX.toHexDigits(bucket.getKey().longValue(), prefixWidth);
            List<HamtEntry> group = bucket.getValue();
            if (group.size() == 1) {
                HamtEntry child = group.getFirst();
                ready = ready.thenRun(() -> links.add(
                        new Link(child.cid(), ByteString.copyFromUtf8(prefix + child.name()), child.tsize())));
            } else {
                ready = ready.thenCompose(ignored -> storeHamtShard(group, fanout, remaining))
                        .thenAccept(child -> links.add(
                                new Link(child.cid(), ByteString.copyFromUtf8(prefix), child.totalSize())));
            }
        }

        return ready.thenCompose(ignored -> {
            byte[] data = UnixFs.encodeHamtShard(fanout, buckets.navigableKeySet(), links);
            long dagSize = links.stream().mapToLong(Link::totalSize).reduce(data.length, Math::addExact);
            return blockService.put(data, Cid.Codec.DagProtobuf).thenApply(cid -> new Link(cid, ByteString.EMPTY, dagSize));
        });
    }

    private record HamtEntry(String name, Cid cid, long tsize, long hash) {
    }

    /** Return entry names with the same traversal order, deadline and cancellation as {@link #listDirectoryEntries}. */
    public CompletableFuture<List<String>> listDirectory(String dirCid) {
        return listDirectory(dirCid, entries -> entries.stream().map(DirectoryEntry::name).toList());
    }

    /** A direct UnixFS directory entry with its linked CID. */
    public record DirectoryEntry(String name, String cid) {
    }

    /**
     * List the direct entries of a UnixFS DAG-PB directory in its encoded order.
     * HAMT directories are traversed depth-first. The immutable result contains entry CIDs
     * without fetching their blocks. Only the blocks that make up the directory are required.
     * The configured deadline covers the complete listing and expires with {@link TimeoutException}.
     * Cancelling the returned future stops scheduling further shard reads. An outstanding Bitswap request
     * may still finish in the underlying transport.
     */
    public CompletableFuture<List<DirectoryEntry>> listDirectoryEntries(String dirCid) {
        return listDirectory(dirCid, Function.identity());
    }

    /**
     * Find a direct entry by its exact UTF-8 name. Returns an empty optional when the name is absent.
     * For HAMT, reads only the selected shard path. A missing required block fails the future.
     * The listing deadline and cancellation behavior also apply to this operation.
     */
    public CompletableFuture<Optional<DirectoryEntry>> findDirectoryEntry(String dirCid, String name) {
        if (!UnixFs.validEntryName(name)) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Invalid UnixFS directory entry name"));
        }
        return readDirectory(dirCid, (directory, read) -> {
            if (directory.isHamtShard()) {
                return findHamtEntry(directory, directory.fanout(), hashName(name), Long.SIZE, name, read);
            }
            return CompletableFuture.completedFuture(directory.directoryLinks().stream()
                    .filter(link -> link.name().toStringUtf8().equals(name))
                    .map(link -> new DirectoryEntry(name, link.cid().toString()))
                    .findFirst());
        });
    }

    private <T> CompletableFuture<T> listDirectory(String dirCid, Function<List<DirectoryEntry>, T> project) {
        return readDirectory(dirCid, (directory, read) -> directoryEntries(directory, read).thenApply(project));
    }

    private <T> CompletableFuture<T> readDirectory(String dirCid,
            BiFunction<UnixFs.Node, DirectoryRead<T>, CompletableFuture<T>> operation) {
        Duration timeout = config.directoryListingTimeout();
        if (timeout.isZero() || timeout.isNegative()) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("quarkus.ipfs.directory-listing-timeout must be positive"));
        }

        var read = new DirectoryRead<T>(timeout);
        CompletableFuture.completedFuture(dirCid)
                .thenCompose(cid -> read.load(Cid.decode(cid)))
                .thenComposeAsync(data -> operation.apply(UnixFs.decode(data), read), executor)
                .whenComplete(read::finish);
        return read;
    }

    private CompletableFuture<Optional<DirectoryEntry>> findHamtEntry(UnixFs.Node shard, long fanout, long hash,
            int hashBits, String name, DirectoryRead<?> read) {
        List<HamtLink> links = shard.hamtLinks(fanout);
        int remaining = remainingHashBits(fanout, hashBits);
        int bucket = hamtBucket(hash, remaining, fanout);
        for (HamtLink link : links) {
            if (link.bucket() != bucket) {
                continue;
            }
            if (link.name().isEmpty()) {
                return read.load(link.cid()).thenComposeAsync(
                        data -> findHamtEntry(UnixFs.decode(data), fanout, hash, remaining, name, read), executor);
            }
            if (link.name().equals(name)) {
                return CompletableFuture.completedFuture(Optional.of(new DirectoryEntry(name, link.cid().toString())));
            }
            break;
        }
        return CompletableFuture.completedFuture(Optional.empty());
    }

    private CompletableFuture<List<DirectoryEntry>> directoryEntries(UnixFs.Node directory, DirectoryRead<?> listing) {
        if (directory.isHamtShard()) {
            List<DirectoryEntry> entries = new ArrayList<>();
            return readHamtShard(directory, directory.fanout(), Long.SIZE, entries, new HashSet<>(), listing)
                    .thenApply(ignored -> List.copyOf(entries));
        }
        return CompletableFuture.completedFuture(directory.directoryLinks().stream()
                .map(link -> new DirectoryEntry(link.name().toStringUtf8(), link.cid().toString()))
                .toList());
    }

    private CompletableFuture<Void> readHamtShard(UnixFs.Node shard, long fanout, int hashBits,
            List<DirectoryEntry> entries, Set<String> names, DirectoryRead<?> listing) {
        List<HamtLink> links = shard.hamtLinks(fanout);
        int remainingBits = remainingHashBits(fanout, hashBits);

        var result = CompletableFuture.<Void> completedFuture(null);
        for (HamtLink link : links) {
            if (link.name().isEmpty()) {
                result = result.thenCompose(ignored -> listing.load(link.cid())
                        .thenComposeAsync(
                                bytes -> readHamtShard(UnixFs.decode(bytes), fanout, remainingBits, entries, names, listing),
                                executor));
            } else {
                result = result.thenRun(() -> {
                    if (!names.add(link.name())) {
                        throw new IllegalArgumentException("Duplicate UnixFS HAMT directory entry");
                    }
                    entries.add(new DirectoryEntry(link.name(), link.cid().toString()));
                });
            }
        }
        return result;
    }

    private static long hashName(String name) {
        byte[] utf8 = name.getBytes(StandardCharsets.UTF_8);
        return MurmurHash3.hash128x64(utf8, 0, utf8.length, 0)[0];
    }

    private static int hamtBucket(long hash, int remainingBits, long fanout) {
        // Kubo serializes Murmur3's first 64-bit word big-endian and consumes its high bits first.
        return (int) ((hash >>> remainingBits) & (fanout - 1));
    }

    private static int remainingHashBits(long fanout, int hashBits) {
        int remaining = hashBits - Long.numberOfTrailingZeros(fanout);
        if (remaining < 0) {
            throw new IllegalArgumentException("UnixFS HAMT exceeds the hash depth");
        }
        return remaining;
    }

    private final class DirectoryRead<T> extends CompletableFuture<T> {
        private final long startedAt = System.nanoTime();
        private final long timeoutNanos;
        private CompletableFuture<byte[]> inFlight;
        private volatile boolean cancelled;

        private DirectoryRead(Duration timeout) {
            timeoutNanos = TimeUnit.NANOSECONDS.convert(timeout);
            orTimeout(timeoutNanos, TimeUnit.NANOSECONDS);
            whenComplete((ignored, failure) -> cancelInFlight());
        }

        @Override
        public boolean cancel(boolean mayInterruptIfRunning) {
            synchronized (this) {
                cancelled = true;
            }
            return super.cancel(mayInterruptIfRunning);
        }

        private synchronized CompletableFuture<byte[]> load(Cid cid) {
            if (cancelled || isDone()) {
                return CompletableFuture.failedFuture(new CancellationException());
            }
            if (expired()) {
                return CompletableFuture.failedFuture(timeoutFailure());
            }
            inFlight = dagBytes(cid);
            return inFlight;
        }

        private void finish(T value, Throwable failure) {
            if (cancelled) {
                return;
            }
            if (expired()) {
                completeExceptionally(timeoutFailure());
            } else if (failure != null) {
                completeExceptionally(failure);
            } else {
                complete(value);
            }
        }

        private void cancelInFlight() {
            CompletableFuture<byte[]> active;
            synchronized (this) {
                active = inFlight;
                inFlight = null;
            }
            if (active != null) {
                active.cancel(false);
            }
        }

        private boolean expired() {
            return System.nanoTime() - startedAt >= timeoutNanos;
        }

        private TimeoutException timeoutFailure() {
            return new TimeoutException("UnixFS directory read exceeded its deadline");
        }
    }

    private final class FileImport<T> {
        private final InputStream input;
        private final Function<FileLink, T> resultMapper;
        private final CompletableFuture<T> result = new CompletableFuture<>();
        private final List<List<FileLink>> levels = new ArrayList<>();

        private FileImport(InputStream input, Function<FileLink, T> resultMapper) {
            this.input = input;
            this.resultMapper = resultMapper;
        }

        private void readNext() {
            if (result.isDone()) {
                return;
            }
            try {
                CompletableFuture.supplyAsync(() -> readChunk(input), executor)
                        .thenCompose(this::storeChunk)
                        .whenCompleteAsync((root, failure) -> {
                            if (failure != null) {
                                result.completeExceptionally(failure);
                            } else if (root != null) {
                                result.complete(resultMapper.apply(root));
                            } else {
                                readNext();
                            }
                        }, executor)
                        .exceptionally(failure -> {
                            result.completeExceptionally(failure);
                            return null;
                        });
            } catch (RejectedExecutionException failure) {
                result.completeExceptionally(failure);
            }
        }

        private CompletableFuture<FileLink> storeChunk(byte[] chunk) {
            if (chunk.length == 0 && !levels.isEmpty()) {
                return finish(0);
            }
            int length = chunk.length;
            return blockService.put(chunk, Cid.Codec.Raw)
                    .thenCompose(cid -> append(0, new FileLink(cid, length, length)))
                    .thenCompose(ignored -> length == CHUNK_SIZE ? CompletableFuture.completedFuture(null) : finish(0));
        }

        private CompletableFuture<Void> append(int level, FileLink child) {
            if (level == levels.size()) {
                levels.add(new ArrayList<>());
            }
            var links = levels.get(level);
            if (links.size() < MAX_FILE_LINKS) {
                links.add(child);
                return CompletableFuture.completedFuture(null);
            }

            // Keep each full group until another child arrives, so files within the limit retain their flat root.
            return storeFileNode(links).thenCompose(parent -> {
                links.clear();
                links.add(child);
                return append(level + 1, parent);
            });
        }

        private CompletableFuture<FileLink> finish(int level) {
            var links = levels.get(level);
            if (level == levels.size() - 1) {
                return links.size() == 1 ? CompletableFuture.completedFuture(links.getFirst()) : storeFileNode(links);
            }
            return storeFileNode(links).thenCompose(parent -> append(level + 1, parent))
                    .thenCompose(ignored -> finish(level + 1));
        }

        private CompletableFuture<FileLink> storeFileNode(List<FileLink> links) {
            long fileSize = links.stream().mapToLong(FileLink::fileSize).reduce(0, Math::addExact);
            byte[] data = UnixFs.encodeFile(links, fileSize);
            long dagSize = links.stream().mapToLong(FileLink::dagSize).reduce(data.length, Math::addExact);
            return blockService.put(data, Cid.Codec.DagProtobuf).thenApply(cid -> new FileLink(cid, fileSize, dagSize));
        }
    }

    private static byte[] readChunk(InputStream input) {
        try {
            return input.readNBytes(CHUNK_SIZE);
        } catch (IOException failure) {
            throw new UncheckedIOException("Failed to read file data", failure);
        }
    }

    private CompletableFuture<Long> appendFile(Cid cid, OutputStream output) {
        if (cid.codec == Cid.Codec.Raw) {
            return blockService.get(cid.toString()).thenApplyAsync(bytes -> {
                writeBlock(output, bytes);
                return (long) bytes.length;
            }, executor);
        }
        return dagBytes(cid).thenComposeAsync(bytes -> {
            var node = UnixFs.decode(bytes);
            List<Long> sizes = node.fileBlockSizes();
            writeBlock(output, node.data());
            CompletableFuture<Long> appended = CompletableFuture.completedFuture((long) node.data().length);
            for (int index = 0; index < sizes.size(); index++) {
                Cid child = node.links().get(index).cid();
                long expected = sizes.get(index);
                appended = appended.thenCompose(total -> appendFile(child, output).thenApply(actual -> {
                    if (actual != expected) {
                        throw new IllegalArgumentException("UnixFS file block size does not match its link");
                    }
                    return total + actual;
                }));
            }
            return appended;
        }, executor);
    }

    private static void writeBlock(OutputStream output, byte[] bytes) {
        try {
            if (bytes.length != 0) {
                output.write(bytes);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Failed to write UnixFS file data", failure);
        }
    }

    private CompletableFuture<byte[]> dagBytes(Cid cid) {
        if (cid.codec != Cid.Codec.DagProtobuf) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Expected a UnixFS DAG-PB CID"));
        }
        return blockService.get(cid.toString());
    }
}
