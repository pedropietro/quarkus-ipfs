package org.acme;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import io.ipfs.cid.Cid;
import io.quarkiverse.ipfs.runtime.BlockService;
import io.quarkiverse.ipfs.runtime.DagService;

@Singleton
class ConsumerHamtCheck implements ConsumerSmokeTest.HamtCheck {
    @Inject
    BlockService blocks;

    @Inject
    DagService dag;

    @Inject
    Instance<LookupCheck> lookup;

    @Inject
    Instance<WriteCheck> writer;

    interface WriteCheck {
        void verify(Path output) throws Exception;
    }

    interface LookupCheck {
        void verify(Path fixture, String root, String fanout) throws Exception;
    }

    @Override
    public void verify(Path fixture) throws Exception {
        var output = System.getenv("IPFS_TEST_HAMT_OUTPUT");
        if (output != null) {
            writer.get().verify(Path.of(output));
        }

        var expectedNames = Files.readAllLines(fixture.resolve("names")).stream().sorted().toList();
        for (var fanout : List.of("8", "256")) {
            verifyDirectory(fixture.resolve(fanout), fanout, expectedNames);
        }
    }

    void verifyDirectory(Path sample, String fanout, List<String> expectedNames) throws Exception {
        try (var shards = Files.list(sample.resolve("blocks"))) {
            for (var path : shards.toList()) {
                var stored = blocks.put(Files.readAllBytes(path), Cid.Codec.DagProtobuf).get(15, TimeUnit.SECONDS);
                if (!stored.toString().equals(path.getFileName().toString())) {
                    throw new IllegalStateException("Unexpected shard CID " + stored + " for " + path);
                }
            }
        }

        var root = Files.readString(sample.resolve("root")).strip();
        var expected = Files.readAllLines(sample.resolve("ipfs-ls")).stream().sorted().toList();
        var actual = dag.listDirectoryEntries(root).get(15, TimeUnit.SECONDS).stream()
                .map(entry -> entry.cid() + " " + entry.name()).sorted().toList();
        if (!expected.equals(actual)) {
            throw new IllegalStateException("HAMT name/CID pairs differ from ipfs ls for " + root
                    + " expected " + expected + " but got " + actual);
        }

        var actualNames = dag.listDirectory(root).get(15, TimeUnit.SECONDS).stream().sorted().toList();
        if (!expectedNames.equals(actualNames)) {
            throw new IllegalStateException("Unexpected HAMT names for " + root + " expected " + expectedNames
                    + " but got " + actualNames);
        }
        System.out.printf("Maven Central consumer HAMT fanout=%s shardLevels=%s matched ipfs ls for %d Unicode name/CID pairs.%n",
                fanout, Files.readString(sample.resolve("depth")).strip(), actual.size());
        var lookupFixture = sample.resolve("lookup.tsv");
        if (lookup.isResolvable() || Files.exists(lookupFixture)) {
            lookup.get().verify(lookupFixture, root, fanout);
        }
    }
}
