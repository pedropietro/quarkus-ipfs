package io.quarkiverse.ipfs.it;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.ipfs.cid.Cid;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
public class TransactionalAddFileTest {

    @Test
    void commitsBothNotesAndKeepsTheImportedFile() {
        verifyImport(false, 256 * 1024 + 32, 2);
    }

    @Test
    void rollsBackBothNotesAndKeepsTheImportedFile() {
        verifyImport(true, 256 * 1024 + 37, 0);
    }

    private static void verifyImport(boolean rollback, int size, int expectedNotes) {
        String id = UUID.randomUUID().toString();
        byte[] bytes = UnixFsResourceTest.contents(size);
        String cid = given().queryParam("rollback", rollback)
                .contentType("application/octet-stream").body(bytes)
                .post("/acervo/imports/{id}", id).then().statusCode(200).extract().asString();
        assertEquals(Cid.Codec.DagProtobuf, Cid.decode(cid).codec);
        given().get("/acervo/imports/{id}/notes", id).then().statusCode(200).body(is(Integer.toString(expectedNotes)));
        byte[] stored = given().get("/unixfs/file/{cid}/stream", cid).then().statusCode(200).extract().asByteArray();
        assertArrayEquals(bytes, stored);
    }
}
