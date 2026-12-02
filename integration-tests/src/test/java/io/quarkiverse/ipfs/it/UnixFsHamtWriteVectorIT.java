package io.quarkiverse.ipfs.it;

import static io.restassured.RestAssured.given;
import static java.util.Comparator.comparing;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.google.protobuf.CodedInputStream;

import io.ipfs.cid.Cid;
import io.quarkus.test.junit.QuarkusIntegrationTest;

@QuarkusIntegrationTest
public class UnixFsHamtWriteVectorIT {

    private static final String VECTORS = "/unixfs-hamt/";

    @ParameterizedTest(name = "{0}")
    @CsvFileSource(resources = VECTORS + "roots.tsv", delimiter = '\t')
    void writesAndReadsThePinnedDag(String vector, int fanout, String root, int expectedDepth) throws IOException {
        var blocks = new LinkedHashMap<String, byte[]>();
        for (String[] row : rows("blocks.tsv", vector)) {
            blocks.put(row[1], row[2].equals("-") ? new byte[0] : HexFormat.of().parseHex(row[2]));
        }
        List<Link> expected = rows("entries.tsv", vector).stream()
                .map(row -> new Link(row[1], row[2], Long.parseLong(row[3]))).toList();

        long expectedSize = dagSize(blocks::get, root);
        var leaves = new ArrayList<Link>();
        var shards = new ArrayList<String>();
        assertEquals(expectedDepth, collectLeaves(blocks, root, Integer.toHexString(fanout - 1).length(), leaves, shards));
        assertEquals(expected.stream().sorted(comparing(Link::name)).toList(),
                leaves.stream().sorted(comparing(Link::name)).toList());

        // Leave the targets absent and require the writer to create every shard on each invocation.
        for (String cid : blocks.keySet()) {
            given().delete("/ipfs/block/{cid}", cid).then().statusCode(204);
        }
        Integer defaultOrExplicit = fanout == 256 ? null : fanout;
        assertWritesShards(defaultOrExplicit, expected, root, null, shards, blocks);
        assertWritesShards(defaultOrExplicit, expected, root, expectedSize, shards, blocks);
        assertWritesShards(fanout, expected.reversed(), root, expectedSize, shards, blocks);

        blocks.forEach((cid, bytes) -> {
            if (!shards.contains(cid)) {
                given().contentType("application/octet-stream").body(bytes)
                        .post("/unixfs/block/{cid}", cid).then().statusCode(200).body(is(cid));
            }
        });

        String listing = given().get("/unixfs/directory/{cid}/entries", root).then().statusCode(200).extract().asString();
        assertEquals(expected.stream().map(link -> link.cid() + " " + link.name()).sorted().toList(),
                listing.lines().sorted().toList());
        String names = given().get("/unixfs/directory/{cid}", root).then().statusCode(200).extract().asString();
        assertEquals(expected.stream().map(Link::name).sorted().toList(), names.lines().sorted().toList());
        for (Link entry : expected) {
            given().queryParam("name", entry.name()).get("/unixfs/directory/{cid}/entry", root)
                    .then().statusCode(200).body(is("/ipfs/" + entry.cid()));
        }
        given().queryParam("name", "ausente.txt").get("/unixfs/directory/{cid}/entry", root)
                .then().statusCode(404);
    }

    @Test
    void acceptsCidV0AndRejectsInvalidInputsAndOverflow() {
        String target = "QmUNLLsPACCz1vTn69ixm7JuQ383bFnir6dZbRoMEnj5yX";
        for (int fanout : new int[] { 8, 16, 32, 64, 128, 256, 512, 1024 }) {
            String dir = given().queryParam("fanout", fanout).contentType("text/plain")
                    .body("4\t" + target + "\tfile").post("/unixfs/directory/hamt")
                    .then().statusCode(200).extract().asString();
            given().queryParam("name", "file").get("/unixfs/directory/{cid}/entry", dir)
                    .then().statusCode(200).body(is("/ipfs/" + target));
        }
        for (int fanout : new int[] { 4, 12, 2048 }) {
            given().queryParam("fanout", fanout).contentType("text/plain").body("")
                    .post("/unixfs/directory/hamt").then().statusCode(400);
        }
        for (String entry : List.of("4\tnot-a-cid\tfile", "4\t" + target + "\ta/b", "-1\t" + target + "\tfile",
                Long.MAX_VALUE + "\t" + target + "\tfile",
                (Long.MAX_VALUE / 2 + 1) + "\t" + target + "\tone\n" + (Long.MAX_VALUE / 2 + 1) + "\t" + target + "\ttwo")) {
            given().contentType("text/plain").body(entry).post("/unixfs/directory/hamt").then().statusCode(400);
        }
    }

    @Test
    void composesSizedFilesAndDirectoriesWithoutChangingFileCids() throws IOException {
        assertEquals("bafkreihdwdcefgh4dqkjv67uzcmw7ojee6xedzdetojuzjevtenxquvyku 0", addFileWithSize(new byte[0]));
        assertEquals("bafkreibruh455iawsviqslif5c7uurdcfdemh22mtnytyzvnzn75kpejxy 262144",
                addFileWithSize(UnixFsResourceTest.contents(262144)));

        String file = addFileWithSize(UnixFsResourceTest.contents(262144 + 123));
        assertEquals("bafybeigfexozv7b4huz4kv2dp5ma4ew3wty6h3fgu3savgtsz2dxmvuwum", file.split(" ")[0]);
        assertEquals(dagSize(UnixFsHamtWriteVectorIT::getBlock, file.split(" ")[0]), Long.parseLong(file.split(" ")[1]));

        String empty = createSizedHamt("");
        assertEquals("bafybeifoplefg5piy3pjhlp73q7unqx4hwecxeu7opfqfmg352pkpljt6m 9", empty);
        String nested = createSizedHamt(toHamtEntry(file, "dados.bin"));
        String parent = createSizedHamt(toHamtEntry(nested, "cópia") + "\n" + toHamtEntry(nested, "subdiretório")
                + "\n" + toHamtEntry(empty, "vazio"));
        String[] root = parent.split(" ");
        assertEquals(dagSize(UnixFsHamtWriteVectorIT::getBlock, root[0]), Long.parseLong(root[1]));
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void cancellingEitherFileImportStopsFurtherChunkReads(boolean withSize) {
        given().queryParam("withSize", withSize).post("/unixfs-import-probe")
                .then().statusCode(204);
    }

    private static String addFileWithSize(byte[] bytes) {
        return given().queryParam("withSize", true).contentType("application/octet-stream").body(bytes)
                .post("/unixfs/file").then().statusCode(200).extract().asString();
    }

    private static String toHamtEntry(String link, String name) {
        String[] fields = link.split(" ");
        return fields[1] + "\t" + fields[0] + "\t" + name;
    }

    private static String createSizedHamt(String listing) {
        return given().queryParam("withSize", true).contentType("text/plain; charset=UTF-8").body(listing)
                .post("/unixfs/directory/hamt").then().statusCode(200).extract().asString();
    }

    private static byte[] getBlock(String cid) {
        return given().get("/ipfs/block/{cid}", cid).then().statusCode(200).extract().asByteArray();
    }

    private static void assertWritesShards(Integer fanout, List<Link> entries, String root, Long tsize, List<String> shards,
            Map<String, byte[]> blocks) {
        for (String cid : shards) {
            given().delete("/ipfs/block/{cid}", cid).then().statusCode(204);
            given().get("/ipfs/block/{cid}/has", cid).then().statusCode(200).body(is("false"));
        }
        var request = given().contentType("text/plain; charset=UTF-8");
        if (fanout != null) {
            request.queryParam("fanout", fanout);
        }
        String listing = entries.stream().map(entry -> entry.tsize() + "\t" + entry.cid() + "\t" + entry.name())
                .collect(Collectors.joining("\n"));
        String expected = tsize == null ? root : root + " " + tsize;
        request.queryParam("withSize", tsize != null).body(listing)
                .post("/unixfs/directory/hamt").then().statusCode(200).body(is(expected));

        for (String cid : shards) {
            given().get("/ipfs/block/{cid}/has", cid).then().statusCode(200).body(is("true"));
            assertArrayEquals(blocks.get(cid),
                    given().get("/ipfs/block/{cid}", cid).then().statusCode(200).extract().asByteArray(), cid);
        }
    }

    private static int collectLeaves(Map<String, byte[]> blocks, String shard, int prefixWidth, List<Link> leaves,
            List<String> shards) throws IOException {
        shards.add(shard);
        int depth = 1;
        for (Link link : links(blocks.get(shard))) {
            if (link.name().length() == prefixWidth) {
                depth = Math.max(depth, 1 + collectLeaves(blocks, link.cid(), prefixWidth, leaves, shards));
            } else {
                leaves.add(new Link(link.name().substring(prefixWidth), link.cid(), link.tsize()));
            }
        }
        return depth;
    }

    private static long dagSize(Function<String, byte[]> blocks, String cid) throws IOException {
        byte[] bytes = blocks.apply(cid);
        assertNotNull(bytes, cid);
        long size = bytes.length;
        if (Cid.decode(cid).codec == Cid.Codec.DagProtobuf) {
            for (Link link : links(bytes)) {
                long childSize = dagSize(blocks, link.cid());
                assertEquals(link.tsize(), childSize, cid + "/" + link.name());
                size += childSize;
            }
        }
        return size;
    }

    private static List<Link> links(byte[] bytes) throws IOException {
        var input = CodedInputStream.newInstance(bytes);
        var result = new ArrayList<Link>();
        for (int tag; (tag = input.readTag()) != 0;) {
            if (tag == 18) {
                result.add(readLink(input.readByteArray()));
            } else {
                input.skipField(tag);
            }
        }
        return result;
    }

    private static Link readLink(byte[] bytes) throws IOException {
        var input = CodedInputStream.newInstance(bytes);
        String name = null;
        String cid = null;
        long tsize = -1;
        for (int tag; (tag = input.readTag()) != 0;) {
            switch (tag) {
                case 10 -> cid = Cid.cast(input.readByteArray()).toString();
                case 18 -> name = input.readStringRequireUtf8();
                case 24 -> tsize = input.readUInt64();
                default -> input.skipField(tag);
            }
        }
        assertNotNull(cid);
        assertNotNull(name);
        assertTrue(tsize >= 0, "Every link must carry Tsize, including a zero-byte child");
        return new Link(name, cid, tsize);
    }

    private static List<String[]> rows(String file, String vector) throws IOException {
        var stream = UnixFsHamtWriteVectorIT.class.getResourceAsStream(VECTORS + file);
        assertNotNull(stream, file);
        try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            return reader.lines().map(line -> line.split("\t", -1)).filter(row -> row[0].equals(vector)).toList();
        }
    }

    private record Link(String name, String cid, long tsize) {
    }
}
