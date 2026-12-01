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

    @Override
    public void verify(Path output) throws Exception {
        var baseline = new HashSet<>(blocks.listAll().get(15, TimeUnit.SECONDS));
        var first = addFile("Consumer HAMT payload");
        var second = addFile("Consumer HAMT collision payload");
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
        var nested = dag.makeHamtDirectory(children, fanout).get(15, TimeUnit.SECONDS);
        var empty = dag.makeHamtDirectory(Map.of(), fanout).get(15, TimeUnit.SECONDS);
        var entries = new LinkedHashMap<String, DirectoryLink>();
        entries.put("ação 世界 🐘 25.txt", first);
        entries.put("ação 世界 🐘 28.txt", second);
        entries.put("cópia.txt", first);
        entries.put("subdiretório", new DirectoryLink(nested, localBlock(nested).length + second.tsize()));
        entries.put("vazio", new DirectoryLink(empty, localBlock(empty).length));
        var root = dag.makeHamtDirectory(entries, fanout).get(15, TimeUnit.SECONDS);

        Files.createDirectories(sample);
        Files.writeString(sample.resolve("root"), root + "\n");
        Files.writeString(sample.resolve("nested"), nested + "\n");
        Files.writeString(sample.resolve("empty"), empty + "\n");
        Files.write(sample.resolve("root-ls"), listing(entries));
        Files.write(sample.resolve("nested-ls"), listing(children));
        entries.put("subdiretório/arquivo.txt", second);
        Files.write(sample.resolve("resolve.tsv"), entries.entrySet().stream()
                .map(entry -> entry.getValue().cid() + "\t" + entry.getKey()).toList());
    }

    private DirectoryLink addFile(String content) throws Exception {
        var bytes = content.getBytes(StandardCharsets.UTF_8);
        var cid = dag.addFile(new ByteArrayInputStream(bytes)).get(15, TimeUnit.SECONDS);
        return new DirectoryLink(cid, bytes.length);
    }

    private byte[] localBlock(String cid) throws Exception {
        return blocks.getLocal(cid).get(15, TimeUnit.SECONDS).orElseThrow();
    }

    private static List<String> listing(Map<String, DirectoryLink> entries) {
        return entries.entrySet().stream().map(entry -> entry.getValue().cid() + " " + entry.getKey()).toList();
    }
}
