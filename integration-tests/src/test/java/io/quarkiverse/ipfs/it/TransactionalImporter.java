package io.quarkiverse.ipfs.it;

import java.io.ByteArrayInputStream;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Status;
import jakarta.transaction.TransactionManager;
import jakarta.transaction.Transactional;

import io.quarkiverse.ipfs.runtime.DagService;

/** Calls the extension from a Narayana transaction, the way an application service would. */
@ApplicationScoped
public class TransactionalImporter {

    @Inject
    DagService files;

    @Inject
    DataSource dataSource;

    @Inject
    TransactionManager transactions;

    @Transactional
    public String importFile(byte[] bytes) {
        var workerStatus = new AtomicInteger(-1);
        var input = new ByteArrayInputStream(bytes) {
            @Override
            public synchronized int read(byte[] buffer, int offset, int length) {
                try {
                    workerStatus.set(transactions.getStatus());
                } catch (Exception failure) {
                    workerStatus.set(-2);
                }
                return super.read(buffer, offset, length);
            }
        };
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement()) {
            requireActive("before");
            statement.execute("insert into ipfs_tx_note default values");
            String cid = files.addFile(input).join();
            if (workerStatus.get() == Status.STATUS_ACTIVE) {
                throw new IllegalStateException("IPFS worker inherited the caller transaction");
            }
            requireActive("after");
            statement.execute("insert into ipfs_tx_note default values");
            return cid;
        } catch (SQLException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private void requireActive(String point) {
        try {
            if (transactions.getStatus() != Status.STATUS_ACTIVE) {
                throw new IllegalStateException(point + " status " + transactions.getStatus());
            }
        } catch (IllegalStateException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IllegalStateException(point, failure);
        }
    }
}
