# Quarkus IPFS

**English** · [Português (Brasil)](README.pt-BR.md)

<p>
  <a href="https://github.com/Peergos/nabu/blob/d2454c9af6e05e15d703ef394687857aab2432a9/README.md"><img src="https://raw.githubusercontent.com/Peergos/nabu/d2454c9af6e05e15d703ef394687857aab2432a9/assets/nabu-logo.png" alt="Nabu" width="112"></a>
  <a href="https://quarkus.io/">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="https://design.jboss.org/quarkus/logo/final/PNG/quarkus_logo_horizontal_rgb_1280px_reverse.png">
      <img src="https://design.jboss.org/quarkus/logo/final/PNG/quarkus_logo_horizontal_rgb_1280px_default.png" alt="Quarkus" width="112">
    </picture>
  </a>
  <a href="https://github.com/ipfs-inactive/logo/blob/26a8332e2b1dc7e711561bc03f2e39e0c99e76f6/index.md"><img src="https://raw.githubusercontent.com/ipfs-inactive/logo/26a8332e2b1dc7e711561bc03f2e39e0c99e76f6/vector/ipfs-logo-vector-ice-text.svg" alt="IPFS" width="112"></a>
</p>

[Nabu logo](https://github.com/Peergos/nabu/blob/d2454c9af6e05e15d703ef394687857aab2432a9/README.md) · [Quarkus logo](https://github.com/quarkusio/quarkus#readme) · [IPFS logo](https://github.com/ipfs-inactive/logo/blob/26a8332e2b1dc7e711561bc03f2e39e0c99e76f6/index.md) ([CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/))

Quarkus IPFS embeds a Peergos Nabu node in a Quarkus application. Inject CDI services to store and retrieve blocks by CID, manage peers, and work with DAGs and IPNS. The extension is experimental.

See the [public compatibility contract](docs/designs/public-contract.md) for the CDI API, configuration and Nabu boundary.

## 1.0.0

- The public compatibility contract covers the CDI APIs, configuration keys, and Nabu and IPFS types exposed by the extension.
- The upgrade suite checks that reopening a `FILE` volume written by 0.18.0 with the same key preserves the Peer ID, bytes, and CIDs of files and flat and HAMT directories in JVM and native mode.
- The [migration guide](docs/modules/ROOT/pages/migration-1.0.0.adoc) covers verification and rollback.

## 0.18.0

- `DagService.addFileWithSize` and `makeHamtDirectoryWithSize` return a `DirectoryLink` with the CID and cumulative DAG size (`Tsize`) for use in a parent directory.
- The integration suite checks that a failed subshard write leaves no root, that retrying reproduces the clean CID, and that the directory reopens from the same `FILE` volume with Bitswap disabled.
- The standalone Maven consumer composes a nested HAMT with a repeated multiblock file CID and verifies it with Kubo `ipfs ls`, `ipfs resolve`, and `ipfs dag get`.

## 0.17.0

- `DagService.makeHamtDirectory` writes UnixFS HAMT directories, including empty directories. Each entry supplies its target CID and cumulative DAG size (`Tsize`). The default fanout is 256.
- The interoperability suite verifies that Kubo lists and resolves directories written by the embedded node. The standalone Maven consumer runs the same checks with an empty cache in JVM and native mode.

## 0.16.0

- `DagService.findDirectoryEntry` finds a direct entry by its exact name in flat and HAMT directories. It returns an empty optional for an absent name and fails if a required shard is missing.
- Directory listing and lookup share the deadline configured by `quarkus.ipfs.directory-listing-timeout` (30 seconds by default). Cancellation stops further shard reads.
- The integration suite verifies that listing and lookup still work after restarting with the same `FILE` store and the Bitswap provider stopped. The published consumer compares HAMT results with `ipfs ls` and `ipfs resolve` in JVM and native mode.

## 0.15.0

- `DagService` lists the names and CIDs of direct entries in sharded UnixFS directories. It traverses the HAMT shards without fetching the blocks for named entries and continues to read legacy CIDs.
- The published consumer compares Unicode names and CIDs with `ipfs ls` across multiple HAMT shard levels. It also checks HTTP 413 and cancellation via Nginx HTTPS with a paused upload source and a concurrent transfer.

## 0.14.0

- Kubo closes the HTTP/1.x connection when an early HTTP 413 or cancellation aborts an upload that still owns the connection. The caller retains ownership of the source stream.
- The published consumer checks both cases over authenticated HTTPS in JVM and native mode with separate empty Maven caches. It verifies that the connection closes and a new upload succeeds while the original source is still paused.

## 0.13.0

- Kubo upload and directory RPCs verify the complete HTTP response before returning a CID or a listing. Truncation, error trailers, and response limits are checked before parsing.
- UnixFS integration tests verify legacy CIDs and import parity with Kubo. The JTA tests confirm that a database rollback leaves the imported content readable by CID.
- Maven Central publication checks all pages of workflow history and reports the deployment ID and resume command after a timeout.

## 0.12.1

- Kubo downloads require a valid HTTP ending, the advertised byte count and a clean trailer. A missing terminal chunk fails even when all payload bytes arrive.

## 0.12.0

- Multi-block UnixFS files use the Kubo 0.43 DAG-PB encoding, including an empty link name. The same bytes get the same root CID from `DagService.addFile(InputStream)` and `KuboClient.addFile`. A file of at most one chunk stays a raw block, and its CID is unchanged. Re-importing a multi-block file stored by 0.11.0 or earlier can yield a new root CID. Existing blocks remain readable.
- `DagService.addFile(String, InputStream)` is deprecated and ignores the name, so the content CID stays address-only. Link that CID from `makeDirectory` when the file needs a name.
- Block, DAG, IPNS, and Kubo work runs on a managed executor that does not carry the caller's JTA transaction. Joining those futures inside `@Transactional` leaves the caller's transaction on its own thread.
- `KuboClient.writeFile` keeps reading a Kubo `cat` until 8 MiB is buffered. An HTTPS proxy that finishes a transfer of that size and closes the socket no longer drops the unread tail. A close after every advertised byte has been written still succeeds. A larger unread remainder can still be lost if the caller is slower than that buffer and the peer closes.
- Pushing `v0.12.0` does not publish to Maven Central. After the tag is on `main`, run **Publish to Maven Central** manually from `main` with `release_tag` set to `v0.12.0` and `deployment_id` empty. That run checks out the tag, runs Build, then signs and uploads.

## Embedded node architecture

This diagram follows the embedded Nabu node through Quarkus build and startup. [Original implementation plan](docs/designs/quarkus-ipfs.md#arquitetura-e-contratos)

```mermaid
flowchart LR
    D["deployment — build steps, build-time configuration and native metadata"]
    R["runtime — IpfsRecorder at RUNTIME_INIT"]
    A["Application — CDI beans"]
    N["Nabu — IPFS node and Peer ID"]
    S["RAM or FILE blockstore"]
    D -->|registers| R
    R -->|starts and stops| N
    R -->|selects| S
    A --> N
    N --> S
```

## EGM contracts

The Brazilian Portuguese EGM index links to the runtime, deployment, and integration-test contracts. [EGM documentation](README.pt-BR.md#contratos-egm)

Upgrading from 0.18.0? The [1.0.0 migration guide](docs/modules/ROOT/pages/migration-1.0.0.adoc) covers the public contract and how to reuse and verify your FILE volume and peer identity.

## Quick start

Use Java 21 or newer and a Maven application with the Quarkus 4.0.0 BOM. Choose an available release from Maven Central. [Quarkus IPFS on Maven Central](https://central.sonatype.com/artifact/io.github.pedropietro/quarkus-ipfs)

Add this dependency under `<dependencies>` in your application's `pom.xml`.

```xml
<dependency>
    <groupId>io.github.pedropietro</groupId>
    <artifactId>quarkus-ipfs</artifactId>
    <version>1.0.0</version>
</dependency>
```

The example uses `io.quarkus:quarkus-rest`. Add it if the application does not already use Quarkus REST. The extension POM declares JitPack for the libp2p dependencies. If your repository policy ignores repositories declared by dependencies, add the following to your application's existing `<repositories>` section, or create that section.

```xml
<repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
</repository>
```

Create `src/main/java/org/acme/BlocksResource.java`.

```java
package org.acme;

import java.util.concurrent.CompletionStage;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.ipfs.cid.Cid;
import io.quarkiverse.ipfs.runtime.BlockService;

@Path("/blocks")
public class BlocksResource {

    @Inject
    BlockService blocks;

    @POST
    @Consumes(MediaType.APPLICATION_OCTET_STREAM)
    @Produces(MediaType.TEXT_PLAIN)
    public CompletionStage<String> put(byte[] bytes) {
        return blocks.put(bytes, Cid.Codec.Raw).thenApply(Cid::toString);
    }

    @GET
    @Path("/{cid}")
    @Produces(MediaType.APPLICATION_OCTET_STREAM)
    public CompletionStage<byte[]> get(@PathParam("cid") String cid) {
        return blocks.get(cid);
    }
}
```

From the application directory, run `mvn quarkus:dev`. Send a block and read it back by its CID.

```sh
cid=$(curl -fsS -H 'Content-Type: application/octet-stream' \
  --data-binary 'hello ipfs' http://localhost:8080/blocks)
curl -fsS "http://localhost:8080/blocks/$cid"
```

The response is `hello ipfs`. The default `RAM` store lives for one application run. Block, DAG, IPNS, and Kubo calls use a managed executor that does not carry the caller's JTA transaction, so joining them inside `@Transactional` does not move that transaction onto a worker thread. The IPFS work itself is not part of the transaction. To persist blocks, set `quarkus.ipfs.storage-type=FILE` and `quarkus.ipfs.storage-path` to a dedicated directory that the application can write to. [Storage, Dev Services, and network configuration](docs/modules/ROOT/pages/index.adoc)

## Install from a source checkout

To install a local build from the source checkout, use the Maven Wrapper.

```sh
git clone https://github.com/pedropietro/quarkus-ipfs.git
cd quarkus-ipfs
./mvnw -B -pl deployment -am install -DskipTests
```

On Windows, use `.\mvnw.cmd` in place of `./mvnw`. The build downloads and verifies the pinned Nabu source archive.

## Verify the extension

The Maven Wrapper uses Maven 3.10.2. The JVM suite includes tests against the packaged JAR.

```sh
./mvnw -B clean verify
```

On Linux with Docker, use Mandrel 25 to build and test the Linux native executable. Use a Linux build environment when executing the Linux integration tests.

```sh
bash ./mvnw -B -pl deployment,integration-tests -am clean verify \
  -Dnative -Dquarkus.native.container-build=true -Dnative.surefire.skip=true \
  -Dquarkus.native.builder-image=quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25
```

GitHub Actions publishes the Surefire and Failsafe reports for the JVM and native jobs. [Build workflow](.github/workflows/build.yml)

### Verify UnixFS streaming with a limited heap

The Build workflow imports and reads a 512 MiB UnixFS file with a 64 MiB application heap and checks the output size and SHA-256 digest. The packaged integration-test application uses FILE block storage in its production profile.

```sh
bash integration-tests/src/test/scripts/unixfs-stream.sh jvm integration-tests/target/quarkus-app
bash integration-tests/src/test/scripts/unixfs-stream.sh native integration-tests/target/*-runner
```

### Verify Kubo interoperability

The Build workflow runs the UnixFS, IPNS and authenticated HTTP scenarios against the packaged JVM application and native executable. Each scenario uses Kubo v0.43.1 pinned by digest, with its own internal Docker network. The workflow uploads one log per scenario and includes container logs when a scenario fails.

Run the same suite locally after the corresponding build.

```sh
bash integration-tests/src/test/scripts/kubo-ci.sh jvm integration-tests/target/quarkus-app target/kubo-jvm-logs
bash integration-tests/src/test/scripts/kubo-ci.sh native integration-tests/target/*-runner target/kubo-native-logs
```

### Stream a UnixFS file from Kubo

With the optional CDI `KuboClient` enabled, use `writeFile(cid, output)` to stream a UnixFS file to a caller-owned `OutputStream`. Wait for the returned future before closing the stream. It completes with the number of bytes written. Timeout, cancellation or I/O failure can leave partial output. The client releases the HTTP response on timeout or cancellation. A destination write already in progress can finish after the returned future fails if the destination does not respond to interruption. The client copies the body in 16 KiB blocks. The future succeeds only after a valid HTTP end, the advertised number of bytes and a trailer check.

```java
try (var output = Files.newOutputStream(destination)) {
    long bytesWritten = kubo.writeFile(cid, output).join();
}
```

For authenticated Kubo RPC, grant the configured bearer token access to `/api/v0/cat` for files and `/api/v0/block/get` for raw blocks.

### Import a UnixFS file through Kubo

Call `KuboClient.addFile(input, pin)` to upload a file as a stream and receive its root CID. The client asks Kubo for the same UnixFS layout as the embedded node: CIDv1, SHA-256, 256 KiB chunks, raw leaves, a balanced DAG, and at most 174 links per file node. For the same bytes, that CID matches `DagService.addFile(InputStream)`. That method addresses the bytes alone. `addFile(String, InputStream)` is deprecated and ignores the name so existing callers keep the same CID. Link the CID from `makeDirectory` when the file needs a name. Set `pin` to choose whether Kubo should retain the file during garbage collection. The caller closes the input stream. Grant the bearer token access to `/api/v0/add` for uploads. Both file operations report an error if Kubo sends an `X-Stream-Error` trailer.

```java
try (var input = Files.newInputStream(source)) {
    String cid = kubo.addFile(input, true).join();
}
```

### Verify the Kubo HTTP client

Run the script after the JVM or native build. It starts the packaged application and a Kubo v0.43.1 server with bearer authentication on an isolated Docker network. It verifies a raw block and checks the size and SHA-256 of a 96 MiB UnixFS file streamed through the application with a 64 MiB heap. It also imports an empty file and a 96 MiB file with that heap limit, verifies pinning, and reads each returned CID through both the client and the Kubo CLI.

```sh
bash integration-tests/src/test/scripts/kubo-http.sh jvm integration-tests/target/quarkus-app
bash integration-tests/src/test/scripts/kubo-http.sh native integration-tests/target/*-runner
```

### Verify IPNS with Kubo

Run the script against the packaged JAR or Linux native executable created by the corresponding build.
The script starts the application and two Kubo v0.43.1 peers on an isolated Docker network.
It checks publication and resolution in both directions, including a V2-only record published by Kubo.

```sh
bash integration-tests/src/test/scripts/kubo-ipns.sh jvm integration-tests/target/quarkus-app
bash integration-tests/src/test/scripts/kubo-ipns.sh native integration-tests/target/quarkus-ipfs-integration-tests-1.0.0-runner
```

### Verify UnixFS with Kubo

Build the integration-test JAR with the JVM command above. Start a fresh instance with a 64 MiB HTTP request body limit.

```sh
QUARKUS_HTTP_LIMITS_MAX_BODY_SIZE=64M \
  java -jar integration-tests/target/quarkus-app/quarkus-run.jar
```

In another terminal, start Kubo offline and run the block exchange from the repository root.

```sh
docker run --rm -d --network none --name quarkus-ipfs-kubo --entrypoint sh ipfs/kubo:v0.43.1 -ec '
  ipfs init --profile=test
  exec ipfs daemon --offline
'
# Wait for "Daemon is ready" in docker logs before starting the test.
QUARKUS_URL=http://127.0.0.1:8080 KUBO_CONTAINER=quarkus-ipfs-kubo \
  bash integration-tests/src/test/scripts/kubo-unixfs.sh
docker stop quarkus-ipfs-kubo
```

The test transfers blocks by CID and verifies that both implementations read the original multiblock file and its directory entry. It also checks that a file larger than 256 KiB and a file that needs nested links get the same root CID from the embedded node and from Kubo.

[Maven Central release preparation](docs/publishing-central.md)
