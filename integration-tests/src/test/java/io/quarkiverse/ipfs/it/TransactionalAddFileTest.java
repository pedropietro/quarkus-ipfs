package io.quarkiverse.ipfs.it;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.SQLException;

import javax.sql.DataSource;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.ipfs.cid.Cid;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class TransactionalAddFileTest {

    @Inject
    TransactionalImporter importer;

    @Inject
    DataSource dataSource;

    @BeforeEach
    void emptyNotes() throws SQLException {
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement()) {
            statement.execute("create table if not exists ipfs_tx_note(id identity primary key)");
            statement.execute("delete from ipfs_tx_note");
        }
    }

    @Test
    void joinsAddFileInsideATransactionalMethod() throws SQLException {
        byte[] bytes = UnixFsResourceTest.contents(256 * 1024 + 32);
        String cid = importer.importFile(bytes);
        assertEquals(Cid.Codec.DagProtobuf, Cid.decode(cid).codec);
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement();
                var rows = statement.executeQuery("select count(*) from ipfs_tx_note")) {
            rows.next();
            assertEquals(2, rows.getInt(1));
        }
    }
}
