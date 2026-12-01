package io.quarkiverse.ipfs.it;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.peergos.EmbeddedIpfs;
import org.peergos.HostBuilder;
import org.peergos.RamAddressBook;
import org.peergos.blockstore.RamBlockstore;
import org.peergos.config.IdentitySection;
import org.peergos.protocol.dht.RamRecordStore;

import com.google.protobuf.CodedOutputStream;

import io.ipfs.cid.Cid;
import io.ipfs.multiaddr.MultiAddress;
import io.ipfs.multihash.Multihash;
import io.libp2p.core.crypto.KeyKt;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.restassured.response.Response;

@QuarkusIntegrationTest
@QuarkusTestResource(value = UnixFsHamtDeadlineIT.Provider.class, restrictToAnnotatedClass = true)
public class UnixFsHamtDeadlineIT {
    private static final String PROBE = "/unixfs-listing-probe/{cid}";

    Provider remote;

    @ParameterizedTest(name = "single remote deadline, entries={0}")
    @ValueSource(booleans = { false, true })
    void deadlineIsSharedByAllRemoteShards(boolean entries) throws Exception {
        try (var fixture = fixture()) {
            var listing = list(fixture, entries);
            fixture.first().awaitRequest(listing);
            // Spend part of the budget on the first remote shard, then stall the next one.
            CompletableFuture.delayedExecutor(3, TimeUnit.SECONDS).execute(fixture.first()::release);
            fixture.second().awaitRequest(listing);
            assertEquals(504, listing.get(4, TimeUnit.SECONDS).statusCode());
            fixture.second().release();
            fixture.last().assertNotRequested();
        }
    }

    @ParameterizedTest(name = "cancel remote listing, entries={0}")
    @ValueSource(booleans = { false, true })
    void cancellationStopsBeforeTheNextRemoteShard(boolean entries) throws Exception {
        try (var fixture = fixture()) {
            var listing = list(fixture, entries);
            fixture.first().awaitRequest(listing);
            given().delete(PROBE, fixture.root()).then().statusCode(204);
            assertEquals(409, listing.get(2, TimeUnit.SECONDS).statusCode());
            fixture.first().release();
            fixture.second().assertNotRequested();
        }
    }

    private CompletableFuture<Response> list(Fixture fixture, boolean entries) {
        return CompletableFuture.supplyAsync(() -> given().queryParam("entries", entries)
                .post(PROBE, fixture.root()));
    }

    private Fixture fixture() throws Exception {
        // Connect to the provider before starting the deadline. Only the root is preloaded locally.
        given().get("/ipfs/block/{cid}", remote.warmup).then().statusCode(200);
        var gates = List.of(new Gate(), new Gate(), new Gate());
        Cid[] children = new Cid[gates.size()];
        // The packaged app uses FILE storage, so each run needs distinct remote blocks.
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
        var leaf = new Cid(1, Cid.Codec.Raw, Multihash.Type.sha2_256, digest);
        // These names and their prefixes come from Kubo's fanout-8 fixture.
        var names = List.of("4entry-116", "7entry-63", "3entry-102");
        for (int index = 0; index < children.length; index++) {
            String prefixedName = names.get(index);
            int bitmap = 1 << (prefixedName.charAt(0) - '0');
            children[index] = remote.putShard(shard(bitmap, new Link(prefixedName, leaf)));
            remote.gates.put(children[index], gates.get(index));
            given().get("/ipfs/block/{cid}/has", children[index].toString()).then().statusCode(200).body(is("false"));
        }
        byte[] root = shard(0b1011, new Link("0", children[0]), new Link("1", children[1]), new Link("3", children[2]));
        String cid = remote.putShard(root).toString();
        given().contentType("application/octet-stream").body(root).post("/unixfs/block/{cid}", cid)
                .then().statusCode(200).body(is(cid));
        return new Fixture(cid, gates.get(0), gates.get(1), gates.get(2));
    }

    private record Fixture(String root, Gate first, Gate second, Gate last) implements AutoCloseable {
        @Override
        public void close() {
            first.release();
            second.release();
            last.release();
        }
    }

    private record Gate(CompletableFuture<Void> requested, CompletableFuture<Boolean> allowed) {
        Gate() {
            this(new CompletableFuture<>(), new CompletableFuture<>());
        }

        CompletableFuture<Boolean> onRequest() {
            requested.complete(null);
            return allowed;
        }

        void awaitRequest(CompletableFuture<Response> listing) throws Exception {
            Object first = CompletableFuture.anyOf(requested, listing).get(7, TimeUnit.SECONDS);
            if (first instanceof Response response) {
                throw new AssertionError("Listing finished before requesting its shard: "
                        + response.statusCode() + " " + response.asString());
            }
        }

        void assertNotRequested() {
            assertThrows(TimeoutException.class, () -> requested.get(1, TimeUnit.SECONDS),
                    "A later shard was requested after the listing stopped");
        }

        void release() {
            allowed.complete(true);
        }
    }

    private record Link(String name, Cid cid) {
    }

    private static byte[] shard(int bitmap, Link... links) throws IOException {
        var buffer = new ByteArrayOutputStream();
        var node = CodedOutputStream.newInstance(buffer);
        for (Link link : links) {
            var fieldsBuffer = new ByteArrayOutputStream();
            var fields = CodedOutputStream.newInstance(fieldsBuffer);
            fields.writeByteArray(1, link.cid().toBytes());
            fields.writeString(2, link.name());
            fields.flush();
            node.writeByteArray(2, fieldsBuffer.toByteArray());
        }
        // Type=HAMTShard, one-byte bitmap, Murmur3 hash type, fanout=8.
        node.writeByteArray(1, new byte[] { 8, 5, 18, 1, (byte) bitmap, 40, 0x22, 48, 8 });
        node.flush();
        return buffer.toByteArray();
    }

    public static class Provider implements QuarkusTestResourceLifecycleManager {
        private final Map<Cid, Gate> gates = new ConcurrentHashMap<>();
        private EmbeddedIpfs peer;
        private String warmup;

        @Override
        public Map<String, String> start() {
            var host = new HostBuilder(new RamAddressBook()).generateIdentity();
            var identity = new IdentitySection(KeyKt.marshalPrivateKey(host.getPrivateKey()), host.getPeerId());
            peer = EmbeddedIpfs.build(new RamRecordStore(), new RamBlockstore(), false,
                    List.of(new MultiAddress("/ip4/127.0.0.1/tcp/0")), List.of(), identity,
                    (cid, requester, auth) -> {
                        var gate = gates.get(cid);
                        return gate == null ? CompletableFuture.completedFuture(true) : gate.onRequest();
                    }, Optional.empty());
            try {
                peer.start(true, false);
                byte[] handshake = UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8);
                warmup = peer.blockstore.put(handshake, Cid.Codec.Raw).orTimeout(5, TimeUnit.SECONDS).join().toString();
                return Map.of("quarkus.ipfs.run-bitswap", "true",
                        "quarkus.ipfs.bootstrap-addresses", peer.node.listenAddresses().getFirst().toString(),
                        "quarkus.ipfs.directory-listing-timeout", "6s");
            } catch (RuntimeException | Error failure) {
                try {
                    stop();
                } catch (RuntimeException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw failure;
            }
        }

        @Override
        public void inject(TestInjector injector) {
            injector.injectIntoFields(this, new TestInjector.MatchesType(Provider.class));
        }

        Cid putShard(byte[] data) {
            return peer.blockstore.put(data, Cid.Codec.DagProtobuf).orTimeout(5, TimeUnit.SECONDS).join();
        }

        @Override
        public void stop() {
            gates.values().forEach(Gate::release);
            if (peer != null) {
                try {
                    peer.stop().orTimeout(10, TimeUnit.SECONDS).join();
                } catch (Exception failure) {
                    throw new IllegalStateException("Could not stop the remote Bitswap test peer", failure);
                }
            }
        }
    }
}
