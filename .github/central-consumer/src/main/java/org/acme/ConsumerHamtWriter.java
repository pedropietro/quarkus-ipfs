package org.acme;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import io.quarkiverse.ipfs.runtime.BlockService;
import io.quarkiverse.ipfs.runtime.DagService;
import io.quarkiverse.ipfs.runtime.DagService.DirectoryLink;

@Singleton
class ConsumerHamtWriter implements ConsumerHamtCheck.WriteCheck {
    @Inject
    BlockService blocks;

    @Inject
    DagService dag;

    @Inject
    Instance<SizedWrites> sizedWrites;

    interface SizedWrites {
        DirectoryLink addFile(byte[] bytes) throws Exception;

        DirectoryLink makeDirectory(Map<String, DirectoryLink> entries, int fanout) throws Exception;
    }

    @Override
    public void verify(Path output) throws Exception {
        var baseline = new HashSet<>(blocks.listAll().get(15, TimeUnit.SECONDS));
        var first = addFile("Consumer HAMT payload".getBytes(StandardCharsets.UTF_8));
        var second = addFile(collisionPayload());
        for (int fanout : List.of(8, 256)) {
            writeDirectories(output.resolve(Integer.toString(fanout)), fanout, first, second);
        }

        var exported = Files.createDirectory(output.resolve("blocks"));
        for (var cid : blocks.listAll().get(15, TimeUnit.SECONDS)) {
            if (!baseline.contains(cid)) {
                Files.write(exported.resolve(cid.toString()), localBlock(cid.toString()));
            }
        }
    }

    private void writeDirectories(Path sample, int fanout, DirectoryLink first, DirectoryLink second) throws Exception {
        var children = Map.of("arquivo.txt", second);
        var nested = makeDirectory(children, fanout);
        var empty = makeDirectory(Map.of(), fanout);
        var entries = new LinkedHashMap<String, DirectoryLink>();
        entries.put("ação 世界 🐘 25.txt", first);
        entries.put("ação 世界 🐘 28.txt", second);
        entries.put("cópia.txt", second);
        entries.put("subdiretório", nested);
        entries.put("vazio", empty);
        Files.createDirectories(sample);
        if (sizedWrites.isResolvable()) {
            var root = sizedWrites.get().makeDirectory(entries, fanout);
            Files.writeString(sample.resolve("root"), root.cid() + "\n");
            Files.writeString(sample.resolve("root-tsize"), root.tsize() + "\n");
        } else {
            var cid = dag.makeHamtDirectory(entries, fanout).get(15, TimeUnit.SECONDS);
            Files.writeString(sample.resolve("root"), cid + "\n");
        }
        Files.writeString(sample.resolve("nested"), nested.cid() + "\n");
        Files.writeString(sample.resolve("empty"), empty.cid() + "\n");
        Files.write(sample.resolve("root-ls"), listing(entries));
        Files.write(sample.resolve("nested-ls"), listing(children));
        entries.put("subdiretório/arquivo.txt", second);
        Files.write(sample.resolve("resolve.tsv"), entries.entrySet().stream()
                .map(entry -> entry.getValue().cid() + "\t" + entry.getKey() + "\t" + entry.getValue().tsize()).toList());
    }

    private byte[] collisionPayload() {
        if (!sizedWrites.isResolvable()) {
            return "Consumer HAMT collision payload".getBytes(StandardCharsets.UTF_8);
        }
        byte[] bytes = new byte[256 * 1024 + 123];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) (i % 251);
        }
        return bytes;
    }

    private DirectoryLink addFile(byte[] bytes) throws Exception {
        if (sizedWrites.isResolvable()) {
            return sizedWrites.get().addFile(bytes);
        }
        // The published 0.17.x writer test only imports single-block files.
        var cid = dag.addFile(new ByteArrayInputStream(bytes)).get(15, TimeUnit.SECONDS);
        return new DirectoryLink(cid, bytes.length);
    }

    private DirectoryLink makeDirectory(Map<String, DirectoryLink> entries, int fanout) throws Exception {
        if (sizedWrites.isResolvable()) {
            return sizedWrites.get().makeDirectory(entries, fanout);
        }
        var cid = dag.makeHamtDirectory(entries, fanout).get(15, TimeUnit.SECONDS);
        // Legacy fixtures use this helper only for empty and single-entry directories.
        long size = entries.values().stream().mapToLong(DirectoryLink::tsize).reduce(localBlock(cid).length, Math::addExact);
        return new DirectoryLink(cid, size);
    }

    private byte[] localBlock(String cid) throws Exception {
        return blocks.getLocal(cid).get(15, TimeUnit.SECONDS).orElseThrow();
    }

    private static List<String> listing(Map<String, DirectoryLink> entries) {
        return entries.entrySet().stream().map(entry -> entry.getValue().cid() + " " + entry.getKey()).toList();
    }
}
