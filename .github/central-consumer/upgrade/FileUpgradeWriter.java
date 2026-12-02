package org.acme;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import jakarta.inject.Inject;

import io.quarkiverse.ipfs.runtime.BlockService;
import io.quarkiverse.ipfs.runtime.DagService;
import io.quarkiverse.ipfs.runtime.DagService.DirectoryLink;
import io.quarkiverse.ipfs.runtime.SwarmService;
import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.annotations.QuarkusMain;

@QuarkusMain
public class FileUpgradeWriter implements QuarkusApplication {
    @Inject
    BlockService blocks;

    @Inject
    DagService dag;

    @Inject
    SwarmService swarm;

    @Override
    public int run(String... args) throws Exception {
        var output = Files.createDirectory(Path.of("/tmp/upgrade-manifest"));
        var content = new byte[256 * 1024 + 123];
        for (int i = 0; i < content.length; i++) {
            content[i] = (byte) (i % 251);
        }
        var empty = new byte[0];
        var raw = "Arquivo persistido".getBytes(StandardCharsets.UTF_8);
        var multiblock = writeFile(content);
        var singleBlock = writeFile(raw);
        var emptyFile = writeFile(empty);

        var flatEntries = Map.of("vazio", emptyFile.cid(), "préface.txt", singleBlock.cid());
        var flat = dag.makeDirectory(flatEntries).get(15, TimeUnit.SECONDS);
        var nestedEntries = Map.of("arquivo.bin", multiblock);
        var nested = dag.makeHamtDirectoryWithSize(nestedEntries).get(15, TimeUnit.SECONDS);
        var hamtEntries = Map.of(
                "ação 世界 🐘 25.txt", singleBlock,
                "ação 世界 🐘 28.txt", multiblock,
                "cópia.bin", multiblock,
                "subdiretório", nested);
        var hamt = dag.makeHamtDirectoryWithSize(hamtEntries, 8).get(15, TimeUnit.SECONDS);

        Files.writeString(output.resolve("peer-id"), swarm.getLocalPeerId() + "\n");
        Files.write(output.resolve("files.tsv"), List.of(
                multiblock.cid() + "\t" + sha256(content),
                singleBlock.cid() + "\t" + sha256(raw),
                emptyFile.cid() + "\t" + sha256(empty)));
        writeDirectory(output, flat, flatEntries);
        writeDirectory(output, nested.cid(), namesAndCids(nestedEntries));
        writeDirectory(output, hamt.cid(), namesAndCids(hamtEntries));

        var inventory = new ArrayList<String>();
        for (var cid : blocks.listAll().get(15, TimeUnit.SECONDS)) {
            var bytes = blocks.getLocal(cid.toString()).get(15, TimeUnit.SECONDS).orElseThrow();
            inventory.add(cid + "\t" + sha256(bytes));
        }
        Files.write(output.resolve("blocks.tsv"), inventory);
        System.out.printf("Upgrade source stored %d FILE blocks, three files and flat, nested and sharded directories.%n",
                inventory.size());
        return 0;
    }

    private DirectoryLink writeFile(byte[] bytes) throws Exception {
        return dag.addFileWithSize(new ByteArrayInputStream(bytes)).get(15, TimeUnit.SECONDS);
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static Map<String, String> namesAndCids(Map<String, DirectoryLink> entries) {
        var result = new HashMap<String, String>();
        entries.forEach((name, link) -> result.put(name, link.cid()));
        return result;
    }

    private static void writeDirectory(Path output, String cid, Map<String, String> entries) throws Exception {
        var lines = entries.entrySet().stream()
                .map(entry -> entry.getValue() + " " + entry.getKey()).toList();
        Files.write(output.resolve(cid + ".entries"), lines);
    }
}
