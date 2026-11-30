package io.quarkiverse.ipfs.it;

import java.io.ByteArrayInputStream;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.sql.DataSource;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.transaction.Status;
import jakarta.transaction.SystemException;
import jakarta.transaction.TransactionManager;
import jakarta.transaction.Transactional;

import io.quarkiverse.ipfs.runtime.DagService;
import io.quarkus.runtime.StartupEvent;

/** Calls the extension from a Narayana transaction in the integration-test application. */
@ApplicationScoped
public class TransactionalImporter {

    @Inject
    DagService files;
    @Inject
    DataSource dataSource;
    @Inject
    TransactionManager transactions;

    void createTable(@Observes StartupEvent event) throws SQLException {
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement()) {
            statement.execute("create table if not exists ipfs_tx_note(import_id varchar(36) not null)");
        }
    }

    @Transactional
    public String importFile(String id, byte[] bytes, boolean rollback) throws SQLException {
        var workerRead = new AtomicBoolean();
        var input = new ByteArrayInputStream(bytes) {
            @Override
            public synchronized int read(byte[] buffer, int offset, int length) {
                requireStatus(Status.STATUS_NO_TRANSACTION, "IPFS worker");
                workerRead.set(true);
                return super.read(buffer, offset, length);
            }
        };
        requireStatus(Status.STATUS_ACTIVE, "caller before import");
        try (var connection = dataSource.getConnection();
                var note = connection.prepareStatement("insert into ipfs_tx_note(import_id) values (?)")) {
            note.setString(1, id);
            note.executeUpdate();
            String cid = files.addFile(input).join();
            if (!workerRead.get()) {
                throw new IllegalStateException("IPFS worker did not read the input");
            }
            requireStatus(Status.STATUS_ACTIVE, "caller after import");
            note.executeUpdate();
            if (rollback) {
                throw new RollbackImport(cid);
            }
            return cid;
        }
    }

    public int countNotes(String id) throws SQLException {
        try (var connection = dataSource.getConnection();
                var query = connection.prepareStatement("select count(*) from ipfs_tx_note where import_id = ?")) {
            query.setString(1, id);
            try (var rows = query.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

    private void requireStatus(int expected, String operation) {
        try {
            int actual = transactions.getStatus();
            if (actual != expected) {
                throw new IllegalStateException(operation + ": expected JTA status " + expected + ", got " + actual);
            }
        } catch (SystemException failure) {
            throw new IllegalStateException(operation, failure);
        }
    }

    static final class RollbackImport extends RuntimeException {
        final String cid;

        RollbackImport(String cid) {
            super("Requested rollback after importing " + cid);
            this.cid = cid;
        }
    }
}
