package io.quarkiverse.ipfs.it;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.OutputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;

import org.junit.jupiter.api.Test;

import io.ipfs.cid.Cid;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
public class UnixFsResourceTest {

    @Test
    public void readsEmptySingleChunkAndMultiBlockFiles() {
        for (int size : new int[] { 0, 256 * 1024, 256 * 1024 + 123 }) {
            byte[] bytes = contents(size);
            String cid = addFile(bytes);
            assertEquals(size <= 256 * 1024 ? Cid.Codec.Raw : Cid.Codec.DagProtobuf, Cid.decode(cid).codec);
            byte[] read = given().get("/unixfs/file/{cid}", cid).then().statusCode(200).extract().asByteArray();
            assertArrayEquals(bytes, read);
            byte[] streamed = given().get("/unixfs/file/{cid}/stream", cid).then().statusCode(200).extract().asByteArray();
            assertArrayEquals(bytes, streamed);
        }
    }

    @Test
    public void readsLegacyFileAndDirectoryByTheirOriginalCids() {
        int chunkSize = 256 * 1024;
        byte[] bytes = contents(chunkSize + 123);
        String first = addFile(Arrays.copyOfRange(bytes, 0, chunkSize));
        String last = addFile(Arrays.copyOfRange(bytes, chunkSize, bytes.length));
        String file = UnixFsCompatibilityTest.LEGACY_FILE;
        String directory = UnixFsCompatibilityTest.LEGACY_DIRECTORY;
        putLegacyBlock(file, UnixFsCompatibilityTest.LEGACY_FILE_BLOCK);
        putLegacyBlock(directory, UnixFsCompatibilityTest.LEGACY_DIRECTORY_BLOCK);

        assertArrayEquals(bytes,
                given().get("/unixfs/file/{cid}", file).then().statusCode(200).extract().asByteArray());
        assertArrayEquals(bytes,
                given().get("/unixfs/file/{cid}/stream", file).then().statusCode(200).extract().asByteArray());
        given().get("/unixfs/directory/{cid}", directory).then().statusCode(200).body(is("z.bin\na.bin"));
        given().get("/unixfs/directory/{cid}/entries", directory).then().statusCode(200)
                .body(is(first + " z.bin\n" + last + " a.bin"));
        given().queryParam("name", "a.bin").get("/unixfs/directory/{cid}/entry", directory)
                .then().statusCode(200).body(is("/ipfs/" + last));
        given().queryParam("name", "absent.bin").get("/unixfs/directory/{cid}/entry", directory)
                .then().statusCode(404);
    }

    @Test
    public void streamsMultiblockFilesByTheirV011AndV06Cids() throws Exception {
        byte[] chunk = new byte[256 * 1024];
        assertEquals("bafkreiekhhjkxu4ztk3tyng3er3ijhg56mb44oe3gwbgquhzu4afrg2ksa", addFile(chunk));

        // Before v0.12, file links omitted the empty Name field written by Kubo.
        assertLegacyStream("bafybeidcuqzhzafhc3ejmmhtu4faxgdl5gmpnf4clymx7ubo7av7d3qxqu",
                UnixFsCompatibilityTest.ZERO_CHUNK_LINK.repeat(2) + "0a0e0802188080202080801020808010", chunk, 2);
        // v0.6 used a flat root even when it had more links than the current writer permits.
        assertLegacyStream(UnixFsCompatibilityTest.OLD_FLAT_CID,
                UnixFsCompatibilityTest.ZERO_CHUNK_LINK.repeat(175) + "0ac3050802188080f015" + "20808010".repeat(175),
                chunk, 175);
    }

    private static void assertLegacyStream(String cid, String block, byte[] chunk, int chunks) throws Exception {
        putLegacyBlock(cid, block);
        var expected = MessageDigest.getInstance("SHA-256");
        for (int index = 0; index < chunks; index++) {
            expected.update(chunk);
        }
        var actual = MessageDigest.getInstance("SHA-256");
        try (var input = new DigestInputStream(
                given().get("/unixfs/file/{cid}/stream", cid).then().statusCode(200).extract().asInputStream(), actual)) {
            assertEquals((long) chunk.length * chunks, input.transferTo(OutputStream.nullOutputStream()));
        }
        assertArrayEquals(expected.digest(), actual.digest());
    }

    private static void putLegacyBlock(String cid, String block) {
        given().contentType("application/octet-stream").body(HexFormat.of().parseHex(block))
                .post("/unixfs/block/{cid}", cid).then().statusCode(200).body(is(cid));
    }

    @Test
    public void producesTheSameDirectoryCidForBothInsertionOrders() {
        String file = addFile(contents(5));
        String first = given().post("/unixfs/directory/{cid}", file).then().statusCode(200).extract().asString();
        String second = given().queryParam("reverse", true)
                .post("/unixfs/directory/{cid}", file).then().statusCode(200).extract().asString();
        assertEquals(first, second);
        given().get("/unixfs/directory/{cid}", first).then().statusCode(200).body(is("cópia.bin\npayload.bin"));
    }

    private static String addFile(byte[] bytes) {
        return given().contentType("application/octet-stream").body(bytes)
                .post("/unixfs/file").then().statusCode(200).extract().asString();
    }

    static byte[] contents(int size) {
        byte[] bytes = new byte[size];
        for (int index = 0; index < size; index++) {
            bytes[index] = (byte) (index % 251);
        }
        return bytes;
    }
}
