package org.acme;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import io.quarkiverse.ipfs.runtime.DagService;
import io.quarkiverse.ipfs.runtime.DagService.DirectoryEntry;

@Singleton
class ConsumerHamtLookup implements ConsumerHamtCheck.LookupCheck {
    @Inject
    DagService dag;

    @Override
    public void verify(Path fixture, String root, String fanout) throws Exception {
        int found = 0;
        int missing = 0;
        for (String line : Files.readAllLines(fixture)) {
            String[] fields = line.split("\t", -1);
            if (fields.length != 2 || fields[0].isEmpty()) {
                throw new IllegalArgumentException("Malformed HAMT lookup fixture row: " + line);
            }
            String name = fields[0];
            String cid = fields[1];
            var expected = cid.isEmpty() ? Optional.<DirectoryEntry> empty() : Optional.of(new DirectoryEntry(name, cid));
            var actual = dag.findDirectoryEntry(root, name).get(15, TimeUnit.SECONDS);
            if (!expected.equals(actual)) {
                throw new IllegalStateException("HAMT lookup differs from ipfs resolve for " + name + " in " + root
                        + " expected " + expected + " but got " + actual);
            }
            if (actual.isPresent()) {
                found++;
            } else {
                missing++;
            }
        }
        if (found != 3 || missing != 1) {
            throw new IllegalStateException("Expected two colliding names, a subdirectory and an absent name");
        }
        System.out.printf(
                "Maven Central consumer HAMT fanout=%s matched ipfs resolve for %d Unicode names (including collisions) and %d absent name.%n",
                fanout, found, missing);
    }
}
