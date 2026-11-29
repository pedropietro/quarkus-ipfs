package io.quarkiverse.ipfs.runtime;

/**
 * The extension's asynchronous work shares one executor that does not carry the caller's JTA transaction.
 * Narayana associates a transaction with a single thread. Propagating it onto these workers detaches it from
 * the caller and can fail the commit.
 */
final class IpfsExecutors {
    static final String NAME = "ipfs";

    private IpfsExecutors() {
    }
}
