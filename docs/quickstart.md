# Quarkus IPFS quickstart

[Português (Brasil)](quickstart.pt-BR.md) · [Project README](../README.md)

Install Quarkus IPFS in a Maven application, store a block on the embedded IPFS node, and retrieve it using its content identifier (CID). The node runs inside Quarkus and starts automatically in dev mode. This example needs Java 21 or newer, Maven and `curl`. It runs without Docker or a Kubo daemon.

## Install the extension

This example uses Quarkus IPFS `1.0.0` with the Quarkus `4.0.0` BOM. Check whether the extension version is available on [Maven Central](https://central.sonatype.com/artifact/io.github.pedropietro/quarkus-ipfs). To use a local build, follow [Install from source](#install-from-source) first.

For a new application, create an `ipfs-quickstart` directory and save this `pom.xml` inside it. If you already have a Maven application using the Quarkus `4.0.0` BOM, add the `quarkus-ipfs` dependency and include `quarkus-rest` if it is missing.

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>org.acme</groupId>
    <artifactId>ipfs-quickstart</artifactId>
    <version>1.0.0-SNAPSHOT</version>
    <packaging>quarkus</packaging>

    <properties>
        <quarkus.version>4.0.0</quarkus.version>
        <maven.compiler.release>21</maven.compiler.release>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    </properties>

    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>io.quarkus</groupId>
                <artifactId>quarkus-bom</artifactId>
                <version>${quarkus.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <dependencies>
        <dependency>
            <groupId>io.github.pedropietro</groupId>
            <artifactId>quarkus-ipfs</artifactId>
            <version>1.0.0</version>
        </dependency>
        <dependency>
            <groupId>io.quarkus</groupId>
            <artifactId>quarkus-rest</artifactId>
        </dependency>
    </dependencies>

    <repositories>
        <repository>
            <id>jitpack.io</id>
            <url>https://jitpack.io</url>
        </repository>
    </repositories>

    <build>
        <plugins>
            <plugin>
                <groupId>io.quarkus</groupId>
                <artifactId>quarkus-maven-plugin</artifactId>
                <version>${quarkus.version}</version>
                <extensions>true</extensions>
            </plugin>
            <plugin>
                <artifactId>maven-compiler-plugin</artifactId>
                <version>3.16.0</version>
            </plugin>
        </plugins>
    </build>
</project>
```

JitPack serves the transitive libp2p dependencies. The extension already declares it. If your Maven configuration ignores repositories from dependencies, add the JitPack entry to your application's `<repositories>` section as shown above.

## Create a REST resource

Create `src/main/java/org/acme/BlocksResource.java`. CDI injects `BlockService`. `POST /blocks` stores raw bytes and returns the CID as text. `GET /blocks/{cid}` returns the bytes for that CID.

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

## Run and try it

Run this command from the directory containing the application's `pom.xml`.

```sh
mvn quarkus:dev
```

Once Quarkus is listening on port `8080`, open a second terminal. Send a block, then pass the returned CID to the GET request.

```sh
cid=$(curl -fsS -H 'Content-Type: application/octet-stream' \
  --data-binary 'hello ipfs' http://localhost:8080/blocks)
curl -fsS "http://localhost:8080/blocks/$cid"
```

In PowerShell, use `curl.exe`.

```powershell
$cid = curl.exe -fsS -H 'Content-Type: application/octet-stream' --data-binary 'hello ipfs' http://localhost:8080/blocks
curl.exe -fsS "http://localhost:8080/blocks/$cid"
```

The GET response is `hello ipfs`. The default `RAM` store is cleared when the node restarts, including on a Quarkus live reload.

To try the packaged JVM application, stop dev mode, then build and run the application from the same directory. The same HTTP requests work against the packaged application.

```sh
mvn package
java -jar target/quarkus-app/quarkus-run.jar
```

## Keep blocks across restarts

Add these settings to `src/main/resources/application.properties` to use a dedicated writable directory for block storage.

```properties
quarkus.ipfs.storage-type=FILE
quarkus.ipfs.storage-path=./var/ipfs
```

Stop and restart `mvn quarkus:dev`, then run both requests again to store and read a block with `FILE` enabled. Keep that CID, restart from the same application directory, and repeat only the GET request to verify the block survived. For a packaged application, set `storage-type` at build time. Set `storage-path` at runtime to point to the same volume on each restart.

## Install from source

Use Git and the extension's Maven Wrapper to install version `1.0.0` in your local Maven repository. The build downloads and verifies the pinned Nabu source archive.

```sh
git clone --branch v1.0.0 https://github.com/pedropietro/quarkus-ipfs.git
cd quarkus-ipfs
./mvnw -B -pl deployment -am install -DskipTests
```

On Windows, use `.\mvnw.cmd` in place of `./mvnw`. Return to your application's directory and use the same dependency coordinates and version shown above.

## Use the CDI APIs

Inject these services from `io.quarkiverse.ipfs.runtime` the same way as `BlockService` in the REST example. For methods that return `CompletableFuture<T>`, the tables show the value `T` you get on completion. Block, DAG, IPNS, and Kubo operations use a managed executor outside the caller's JTA transaction.

### Blocks with `BlockService`

| Method | Result and use |
| --- | --- |
| `put(data, codec)` | Stores the bytes with the specified `Cid.Codec` and returns a `Cid`. |
| `get(cid)` | Returns the block as `byte[]`. Checks local storage first and, when Bitswap is enabled, can fetch and store a missing block from a peer. |
| `getLocal(cid)` | Returns `Optional<byte[]>`. An empty optional means the block is absent from local storage. |
| `has(cid)` | Returns a `Boolean` indicating whether the block is present locally. |
| `listAll()` | Returns a `List<Cid>` of locally stored blocks. |
| `remove(cid)` | Removes the local block and returns a `Boolean` indicating whether it was removed. Files or directories that reference the block can become unreadable. |

An invalid CID fails the future with `IllegalArgumentException`. For `get`, a missing block fails with `NoSuchElementException` and a failed Bitswap lookup with `BlockService.BlockFetchException`.

### UnixFS files and directories with `DagService`

| Method | Result and use |
| --- | --- |
| `addFile(InputStream)` | Imports a file and returns its root CID as a `String`. The CID addresses the file bytes. |
| `addFileWithSize(InputStream)` | Imports a file and returns a `DirectoryLink` for use in a HAMT directory. |
| `getFile(cid)` | Reads the entire UnixFS file into memory and returns `byte[]`. |
| `writeFile(cid, output)` | Streams the file to an `OutputStream` and returns the byte count as a `Long`. On failure, the output can contain partial data. |
| `makeDirectory(entries)` | Creates a flat directory from a `Map<String, String>` of names to existing CIDs and returns the directory CID as a `String`. |
| `makeHamtDirectory(entries)` and `makeHamtDirectory(entries, fanout)` | Create a sharded directory from a `Map<String, DirectoryLink>` and return its root CID as a `String`. |
| `makeHamtDirectoryWithSize(entries)` and `makeHamtDirectoryWithSize(entries, fanout)` | Create a sharded directory and return its `DirectoryLink` for use in a parent HAMT directory. |
| `listDirectory(dirCid)` | Returns a `List<String>` of direct entry names in the directory's encoded order. |
| `listDirectoryEntries(dirCid)` | Returns a `List<DirectoryEntry>` with the names and linked CIDs of the direct entries in the same order. |
| `findDirectoryEntry(dirCid, name)` | Returns an `Optional<DirectoryEntry>` for the exact name. An absent name returns an empty optional. A missing required block fails the future. |

`DirectoryLink` exposes `cid()` and `tsize()`, the cumulative DAG size in bytes. `DirectoryEntry` exposes `name()` and `cid()`. The default HAMT fanout is `256`. An explicit fanout must be a power of two from `8` through `1024`. Listing and lookup support flat and HAMT directories and share the deadline set by `quarkus.ipfs.directory-listing-timeout`.

The deprecated `addFile(String, InputStream)` overload ignores the name. Store a name by linking the imported CID from a directory.

With an injected `DagService dag`, this example imports `notes.txt`, finds it by name in a HAMT directory, and streams a copy to disk. Use the snippet in a blocking method that handles `IOException`. It uses `java.nio.file.Files`, `java.nio.file.Path`, and `java.util.Map`. The caller closes each stream after the future completes.

```java
DagService.DirectoryLink file;
try (var input = Files.newInputStream(Path.of("notes.txt"))) {
    file = dag.addFileWithSize(input).join();
}

String directoryCid = dag.makeHamtDirectory(Map.of("notes.txt", file)).join();
var entry = dag.findDirectoryEntry(directoryCid, "notes.txt").join().orElseThrow();
try (var output = Files.newOutputStream(Path.of("notes-copy.txt"))) {
    dag.writeFile(entry.cid(), output).join();
}
```

### Mutable names with `IpnsService`

| Method | Result and use |
| --- | --- |
| `getLocalIpnsName()` | Returns the local IPNS name as a base58 Peer ID `String`. |
| `publish(value, sequence, hoursTtl)` | Publishes a signed value such as `/ipfs/<CID>` under the local name and returns the number of DHT peers that received it as an `Integer`. Increase `sequence` for updates. The record expires after `hoursTtl` hours. |
| `resolve(peerIdBase58, minResults)` | Returns the `String` value with the highest sequence among the valid records found. `minResults` is the target number of valid records for the lookup. The future fails on timeout or when no valid record is found. |

Configure `quarkus.ipfs.bootstrap-addresses` to join the DHT and share records with other peers. Reuse the same node identity to retain the same IPNS name across restarts. [Configuration reference](modules/ROOT/pages/config-reference.adoc)

#### Publish and resolve an IPNS name locally

Create `src/main/java/org/acme/NamesResource.java`. The publisher signs a path such as `/ipfs/<CID>` with the node's identity. The GET endpoint resolves the publisher's base58 Peer ID.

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
import jakarta.ws.rs.core.Response;

import io.quarkiverse.ipfs.runtime.IpnsService;

@Path("/names")
@Produces(MediaType.TEXT_PLAIN)
public class NamesResource {
    @Inject
    IpnsService ipns;

    @POST
    @Path("/{sequence}")
    @Consumes(MediaType.TEXT_PLAIN)
    public CompletionStage<Response> publish(@PathParam("sequence") long sequence, String value) {
        return ipns.publish(value.strip(), sequence, 24)
                .thenApply(replicas -> Response.ok(ipns.getLocalIpnsName())
                        .header("X-IPNS-Replicas", replicas)
                        .build());
    }

    @GET
    @Path("/{name}")
    public CompletionStage<String> resolve(@PathParam("name") String name) {
        return ipns.resolve(name, 1);
    }
}
```

Run the application in dev mode. Store a block, replace `CID` with the first response, and replace `PEER_ID` with the body of the publication response. Use `curl.exe` in PowerShell.

```sh
curl -fsS -H 'Content-Type: application/octet-stream' --data-binary 'hello ipfs' http://localhost:8080/blocks
curl -fsS -i -H 'Content-Type: text/plain' --data-binary '/ipfs/CID' http://localhost:8080/names/1
curl -fsS http://localhost:8080/names/PEER_ID
```

The GET returns the published `/ipfs/<CID>` path. With the default empty bootstrap list, `X-IPNS-Replicas` can be `0` because the publishing node stores the signed record locally. Keep the same application instance running for the lookup. To point the name at a new CID, send the new path to `POST /names/2` and resolve the same Peer ID again.

#### Resolve an IPNS name from another node

Use the application with `BlocksResource` and `NamesResource` on two embedded nodes. The resolver bootstraps from the publisher's swarm multiaddress. Nabu's WAN DHT filters loopback and private IPv4 addresses when routing to peers, so this example uses `192.0.2.0/24`, a subnet reserved for documentation, on an isolated Docker network. [Docker internal networks](https://docs.docker.com/reference/cli/docker/network/create) · [IPv4 documentation addresses](https://www.rfc-editor.org/rfc/rfc5737.html)

From the application directory, build the JAR and start the publisher. On Windows, run the commands in PowerShell with Docker in Linux container mode. Wait for Quarkus to report `Listening on` in `docker logs quickstart-ipns-publisher`.

```sh
mvn package
docker network create --internal --subnet 192.0.2.0/24 quickstart-ipns
docker run --rm -d --name quickstart-ipns-publisher --network quickstart-ipns --ip 192.0.2.2 --mount "type=bind,source=${PWD}/target/quarkus-app,target=/app,readonly" --workdir /tmp -e QUARKUS_HTTP_HOST=127.0.0.1 -e QUARKUS_IPFS_SWARM_ADDRESSES=/ip4/192.0.2.2/tcp/4001 --entrypoint java quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25 -jar /app/quarkus-run.jar
```

Store a block on the publisher and substitute its CID for `CID` in the publication request. Save the response, which is the publisher's base58 Peer ID.

```sh
docker exec quickstart-ipns-publisher curl -fsS -H 'Content-Type: application/octet-stream' --data-binary 'hello from the publisher' http://127.0.0.1:8080/blocks
docker exec quickstart-ipns-publisher curl -fsS -H 'Content-Type: text/plain' --data-binary '/ipfs/CID' http://127.0.0.1:8080/names/1
```

Replace `PEER_ID` with that response in both commands below. `QUARKUS_IPFS_BOOTSTRAP_ADDRESSES` sets `quarkus.ipfs.bootstrap-addresses` on the resolver. The publisher's `QUARKUS_IPFS_SWARM_ADDRESSES` makes it listen on the IP and port used in that bootstrap multiaddress. Wait for `Listening on` in `docker logs quickstart-ipns-resolver` before sending the GET request.

```sh
docker run --rm -d --name quickstart-ipns-resolver --network quickstart-ipns --ip 192.0.2.3 --mount "type=bind,source=${PWD}/target/quarkus-app,target=/app,readonly" --workdir /tmp -e QUARKUS_HTTP_HOST=127.0.0.1 -e QUARKUS_IPFS_SWARM_ADDRESSES=/ip4/192.0.2.3/tcp/4001 -e QUARKUS_IPFS_BOOTSTRAP_ADDRESSES=/ip4/192.0.2.2/tcp/4001/p2p/PEER_ID --entrypoint java quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25 -jar /app/quarkus-run.jar
docker exec quickstart-ipns-resolver curl -fsS --max-time 35 http://127.0.0.1:8080/names/PEER_ID
```

The second node returns the same `/ipfs/<CID>` path. Because the record was published before the resolver started, the publisher must stay running to answer the lookup. When finished, stop both containers and remove the demo network.

```sh
docker stop quickstart-ipns-resolver quickstart-ipns-publisher
docker network rm quickstart-ipns
```

#### Exchange IPNS names with Kubo

Reuse `BlocksResource` and `NamesResource`. The embedded node and Kubo exchange signed IPNS records through the WAN DHT. Use the addresses below only on this internal Docker network, where both implementations accept them for DHT routing. Run the commands from the application directory. On Windows, use PowerShell with Docker in Linux container mode.

Choose the JVM setup below or [build and run Quarkus in native mode](#build-and-run-quarkus-in-native-mode). Both modes use the same commands to publish and resolve names.

To follow a name all the way to the file contents, see [Publish an IPNS name and retrieve its UnixFS file](#publish-an-ipns-name-and-retrieve-its-unixfs-file).

##### Package the application for JVM mode

From the Maven application directory, package the application.

```sh
mvn package
```

##### Start Kubo and read its Peer ID

Start Kubo 0.43.1 as a DHT server on an internal Docker network. The command clears the default bootstrap list and disables delegated routers and publishers for this network. It also lets Kubo broadcast Bitswap requests to the connected peer in the UnixFS example. [Kubo broadcast control](https://github.com/ipfs/kubo/blob/v0.43.1/docs/config.md#internalbitswapbroadcastcontrolenable)

```sh
docker network create --internal --subnet 11.23.42.0/24 quickstart-kubo-ipns
docker run --rm -d --name quickstart-kubo-ipns-kubo --network quickstart-kubo-ipns --ip 11.23.42.3 --entrypoint sh ipfs/kubo:v0.43.1 -ec 'ipfs init --profile=server && ipfs bootstrap rm --all && ipfs config Routing.Type dhtserver && ipfs config --json Routing.DelegatedRouters [] && ipfs config --json Ipns.DelegatedPublishers [] && ipfs config --json Internal.Bitswap.BroadcastControl.Enable false && exec ipfs daemon'
```

Wait for `Daemon is ready` in `docker logs quickstart-kubo-ipns-kubo`, then read Kubo's base58 Peer ID.

```sh
docker exec quickstart-kubo-ipns-kubo ipfs id '--format=<id>'
```

##### Start Quarkus in JVM mode

Replace `KUBO_PEER_ID` in the bootstrap multiaddress with that output. Start Quarkus and wait for `Listening on` in `docker logs quickstart-kubo-ipns-quarkus`.

```sh
docker run --rm -d --name quickstart-kubo-ipns-quarkus --network quickstart-kubo-ipns --ip 11.23.42.2 --mount "type=bind,source=${PWD}/target/quarkus-app,target=/app,readonly" --workdir /tmp -e QUARKUS_HTTP_HOST=127.0.0.1 -e QUARKUS_IPFS_SWARM_ADDRESSES=/ip4/11.23.42.2/tcp/4001 -e QUARKUS_IPFS_BOOTSTRAP_ADDRESSES=/ip4/11.23.42.3/tcp/4001/p2p/KUBO_PEER_ID --entrypoint java quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25 -jar /app/quarkus-run.jar
```

##### Build and run Quarkus in native mode

The native example was tested with the extension built using [Install from source](#install-from-source).

From the Maven application directory, build a Linux executable using Mandrel in Docker. Use PowerShell with Docker in Linux container mode on Windows. [Quarkus native build guide](https://quarkus.io/guides/building-native-image/)

```sh
mvn package '-Dquarkus.native.enabled=true' '-Dquarkus.native.container-build=true' '-Dquarkus.native.builder-image=quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25' '-Dquarkus.native.builder-image.pull=missing'
```

The sample POM produces `target/ipfs-quickstart-1.0.0-SNAPSHOT-runner`. If you changed the artifact ID or version, use your runner's filename in the command below. Follow [Start Kubo and read its Peer ID](#start-kubo-and-read-its-peer-id) to start a fresh Kubo 0.43.1 container.

Replace `KUBO_PEER_ID` with the ID returned by Kubo. Run the executable in the same Linux image used to build it. The startup command copies the executable into the container's writable `/tmp` directory and sets its execute permission there.

```sh
docker run --rm -d --name quickstart-kubo-ipns-quarkus --network quickstart-kubo-ipns --ip 11.23.42.2 --mount "type=bind,source=${PWD}/target,target=/app,readonly" --workdir /tmp -e QUARKUS_HTTP_HOST=127.0.0.1 -e QUARKUS_IPFS_RUN_BITSWAP=true -e QUARKUS_IPFS_SWARM_ADDRESSES=/ip4/11.23.42.2/tcp/4001 -e QUARKUS_IPFS_BOOTSTRAP_ADDRESSES=/ip4/11.23.42.3/tcp/4001/p2p/KUBO_PEER_ID --entrypoint sh quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25 -ec 'cp /app/ipfs-quickstart-1.0.0-SNAPSHOT-runner /tmp/quickstart-runner && chmod +x /tmp/quickstart-runner && exec /tmp/quickstart-runner'
```

Wait for `Listening on` in `docker logs quickstart-kubo-ipns-quarkus`. Check that the startup line includes `native`, then follow both IPNS publication and resolution examples below.

##### Publish with Quarkus and resolve with Kubo

Store a block and replace `QUARKUS_CID` with the returned CID. The publication response should show `X-IPNS-Replicas: 1`. Copy its body as `QUARKUS_PEER_ID` for the Kubo lookup.

```sh
docker exec quickstart-kubo-ipns-quarkus curl -fsS -H 'Content-Type: application/octet-stream' --data-binary 'hello from Quarkus' http://127.0.0.1:8080/blocks
docker exec quickstart-kubo-ipns-quarkus curl -fsS -i -H 'Content-Type: text/plain' --data-binary '/ipfs/QUARKUS_CID' http://127.0.0.1:8080/names/1
docker exec quickstart-kubo-ipns-kubo ipfs --timeout=25s name resolve --nocache /ipns/QUARKUS_PEER_ID
```

Kubo returns `/ipfs/QUARKUS_CID`. The `--nocache` flag makes the command look up the record without using a cached result. [Kubo CLI reference](https://docs.ipfs.tech/reference/kubo/cli/#ipfs-name-resolve)

##### Publish with Kubo and resolve with Quarkus

Import a file into Kubo and replace `KUBO_CID` with the returned CID. Publish with `--v1compat=false` to create a V2-only record. In the GET request, use `KUBO_PEER_ID` from `ipfs id` because `IpnsService.resolve` expects the base58 Peer ID. [Kubo CLI reference](https://docs.ipfs.tech/reference/kubo/cli/#ipfs-name-publish)

```sh
docker exec quickstart-kubo-ipns-kubo sh -ec 'echo hello-from-kubo | ipfs add -Q --cid-version=1'
docker exec quickstart-kubo-ipns-kubo ipfs --timeout=25s name publish --resolve=false --v1compat=false --sequence=1 /ipfs/KUBO_CID
docker exec quickstart-kubo-ipns-quarkus curl -fsS --max-time 35 http://127.0.0.1:8080/names/KUBO_PEER_ID
```

Quarkus returns `/ipfs/KUBO_CID`. When finished, stop the two containers and remove their network.

```sh
docker stop quickstart-kubo-ipns-quarkus quickstart-kubo-ipns-kubo
docker network rm quickstart-kubo-ipns
```

### UnixFS interoperability with Kubo over Bitswap

Install a local build of the extension from the checkout that includes the Bitswap reply-stream fix. From the extension checkout, run the Maven Wrapper install command shown in [Install from source](#install-from-source). Use that checkout's version for the application dependency.

Create `src/main/java/org/acme/UnixFsFilesResource.java`. The POST imports a file into the embedded node and returns its UnixFS root CID. The GET streams the file by CID. `DagService` uses Bitswap to fetch missing blocks from the connected Kubo peer. Quarkus manages the HTTP streams, and `@Blocking` lets the resource wait for each transfer on a worker thread.

```java
package org.acme;

import java.io.InputStream;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.StreamingOutput;

import io.quarkiverse.ipfs.runtime.DagService;
import io.smallrye.common.annotation.Blocking;

@Path("/unixfs/files")
public class UnixFsFilesResource {
    @Inject
    DagService dag;

    @POST
    @Blocking
    @Consumes(MediaType.APPLICATION_OCTET_STREAM)
    @Produces(MediaType.TEXT_PLAIN)
    public String upload(InputStream input) {
        return dag.addFile(input).join();
    }

    @GET
    @Blocking
    @Path("/{cid}")
    @Produces(MediaType.APPLICATION_OCTET_STREAM)
    public StreamingOutput download(@PathParam("cid") String cid) {
        return output -> dag.writeFile(cid, output).join();
    }
}
```

For JVM mode, follow the steps from [Package the application for JVM mode](#package-the-application-for-jvm-mode) through [Start Quarkus in JVM mode](#start-quarkus-in-jvm-mode). Keep `quarkus.ipfs.run-bitswap=true`, the default. For native mode, follow [Build and run Quarkus in native mode](#build-and-run-quarkus-in-native-mode) and return here after both containers are running. Each transfer uses a 640 KiB file to exercise retrieval of the UnixFS root and its data blocks.

#### Import with Kubo and retrieve with Quarkus

Create a file in Kubo and import it as UnixFS. Substitute the returned root CID for `KUBO_CID`. The GET streams the reconstructed file to disk in the Quarkus container.

```sh
docker exec quickstart-kubo-ipns-kubo dd if=/dev/urandom of=/tmp/from-kubo.bin bs=1024 count=640
docker exec quickstart-kubo-ipns-kubo ipfs add -Q --cid-version=1 --raw-leaves=true --chunker=size-262144 /tmp/from-kubo.bin
docker exec quickstart-kubo-ipns-quarkus curl -fsS --max-time 60 --output /tmp/from-kubo.bin http://127.0.0.1:8080/unixfs/files/KUBO_CID
docker exec quickstart-kubo-ipns-kubo sha256sum /tmp/from-kubo.bin
docker exec quickstart-kubo-ipns-quarkus sha256sum /tmp/from-kubo.bin
docker exec quickstart-kubo-ipns-kubo ipfs bitswap stat
```

The two SHA-256 digests should match. Kubo's Bitswap statistics show the number of blocks sent.

#### Import with Quarkus and retrieve with Kubo

Create and import a different file inside the Quarkus container. Substitute the returned root CID for `QUARKUS_CID`. `ipfs cat` fetches the root and file blocks via Bitswap and reconstructs the file in the Kubo container.

```sh
docker exec quickstart-kubo-ipns-quarkus dd if=/dev/urandom of=/tmp/from-quarkus.bin bs=1024 count=640
docker exec quickstart-kubo-ipns-quarkus curl -fsS --max-time 60 -H 'Content-Type: application/octet-stream' --data-binary '@/tmp/from-quarkus.bin' http://127.0.0.1:8080/unixfs/files
docker exec quickstart-kubo-ipns-kubo sh -ec 'ipfs --timeout=60s cat /ipfs/QUARKUS_CID > /tmp/from-quarkus.bin'
docker exec quickstart-kubo-ipns-quarkus sha256sum /tmp/from-quarkus.bin
docker exec quickstart-kubo-ipns-kubo sha256sum /tmp/from-quarkus.bin
docker exec quickstart-kubo-ipns-kubo ipfs bitswap stat
```

The two SHA-256 digests should match. Kubo's Bitswap statistics show the number of blocks received. Stop both containers and remove the network when finished.

```sh
docker stop quickstart-kubo-ipns-quarkus quickstart-kubo-ipns-kubo
docker network rm quickstart-kubo-ipns
```

#### Publish an IPNS name and retrieve its UnixFS file

Use `NamesResource` from [the IPNS example](#publish-and-resolve-an-ipns-name-locally) and `UnixFsFilesResource` from this section. Follow [Build and run Quarkus in native mode](#build-and-run-quarkus-in-native-mode) to start fresh Quarkus and Kubo 0.43.1 containers, then return here. Sequence 1 assumes a new IPNS name on each node.

In each direction, import a different 640 KiB file only on the publishing node. The resolver first returns the `/ipfs/<CID>` path. Use that result to fetch the file blocks over Bitswap. Record Kubo's counters before the first transfer.

```sh
docker exec quickstart-kubo-ipns-kubo ipfs bitswap stat --enc=json
```

##### Publish with native Quarkus and retrieve with Kubo

Create and import the file in the Quarkus container. Save the root CID returned by the POST as `QUARKUS_CID`.

```sh
docker exec quickstart-kubo-ipns-quarkus dd if=/dev/urandom of=/tmp/ipns-from-quarkus.bin bs=1024 count=640
docker exec quickstart-kubo-ipns-quarkus curl -fsS --max-time 60 -H 'Content-Type: application/octet-stream' --data-binary '@/tmp/ipns-from-quarkus.bin' http://127.0.0.1:8080/unixfs/files
```

Publish `/ipfs/QUARKUS_CID` at sequence 1. Check for `X-IPNS-Replicas: 1` and save the response body as `QUARKUS_PEER_ID`.

```sh
docker exec quickstart-kubo-ipns-quarkus curl -fsS -i -H 'Content-Type: text/plain' --data-binary '/ipfs/QUARKUS_CID' http://127.0.0.1:8080/names/1
```

Replace `QUARKUS_PEER_ID` with that base58 Peer ID. Kubo should resolve it to the published `/ipfs/QUARKUS_CID` path.

```sh
docker exec quickstart-kubo-ipns-kubo ipfs --timeout=25s name resolve --nocache /ipns/QUARKUS_PEER_ID
```

Replace `RESOLVED_PATH` below with the full `/ipfs/<CID>` returned by the previous command. The SHA-256 digests should match, and Kubo's `BlocksReceived` counter should increase.

```sh
docker exec quickstart-kubo-ipns-kubo sh -ec 'ipfs --timeout=60s cat RESOLVED_PATH > /tmp/ipns-from-quarkus.bin'
docker exec quickstart-kubo-ipns-quarkus sha256sum /tmp/ipns-from-quarkus.bin
docker exec quickstart-kubo-ipns-kubo sha256sum /tmp/ipns-from-quarkus.bin
docker exec quickstart-kubo-ipns-kubo ipfs bitswap stat --enc=json
```

##### Publish with Kubo and retrieve with native Quarkus

Create and import another file in Kubo. Save the root CID returned by `ipfs add` as `KUBO_CID`.

```sh
docker exec quickstart-kubo-ipns-kubo dd if=/dev/urandom of=/tmp/ipns-from-kubo.bin bs=1024 count=640
docker exec quickstart-kubo-ipns-kubo ipfs add -Q --cid-version=1 --raw-leaves=true --chunker=size-262144 /tmp/ipns-from-kubo.bin
```

Substitute `KUBO_CID` and publish a V2-only record. In the GET request, use the base58 `KUBO_PEER_ID` from `ipfs id`. Quarkus should resolve the name to `/ipfs/KUBO_CID`.

```sh
docker exec quickstart-kubo-ipns-kubo ipfs --timeout=25s name publish --resolve=false --v1compat=false --sequence=1 /ipfs/KUBO_CID
docker exec quickstart-kubo-ipns-quarkus curl -fsS --max-time 35 http://127.0.0.1:8080/names/KUBO_PEER_ID
```

Replace `RESOLVED_CID` with just the CID from that response. The SHA-256 digests should match, and Kubo's `BlocksSent` counter should increase.

```sh
docker exec quickstart-kubo-ipns-quarkus curl -fsS --max-time 60 --output /tmp/ipns-from-kubo.bin http://127.0.0.1:8080/unixfs/files/RESOLVED_CID
docker exec quickstart-kubo-ipns-kubo sha256sum /tmp/ipns-from-kubo.bin
docker exec quickstart-kubo-ipns-quarkus sha256sum /tmp/ipns-from-kubo.bin
docker exec quickstart-kubo-ipns-kubo ipfs bitswap stat --enc=json
```

Stop both containers and remove the network when finished.

```sh
docker stop quickstart-kubo-ipns-quarkus quickstart-kubo-ipns-kubo
docker network rm quickstart-kubo-ipns
```

### Peer connections and node identity

| Method | Result and use |
| --- | --- |
| `SwarmService.connect(multiaddress)` | Dials a remote peer by multiaddress, such as `/ip4/127.0.0.1/tcp/4001/p2p/<PeerID>`. The `CompletableFuture<Void>` completes when the connection is established. |
| `SwarmService.disconnect(peerIdBase58)` | Closes connections to the peer identified by its base58 Peer ID and returns a `CompletableFuture<Void>`. |
| `SwarmService.listPeers()` | Returns the distinct base58 Peer IDs present in the remote multiaddresses of current connections as a `List<String>`. |
| `SwarmService.getSwarmAddresses()` | Returns the local node's listen multiaddresses as a `List<String>`. |
| `SwarmService.getLocalPeerId()` | Returns the local Peer ID as a base58 `String`. |
| `IpfsNodeInfo.getPeerId()` | Returns the local identity as a libp2p `PeerId`. |
| `IpfsNodeInfo.getPeerIdBase58()` | Returns that same Peer ID as a base58 `String`. |
| `IpfsNodeInfo.getPrivateKey()` | Returns the node's private key as a libp2p `PrivKey`. Keep this value secret. |
| `IpfsClient.getNode()` | Returns the same `org.peergos.EmbeddedIpfs` instance that CDI can inject directly. |

The embedded node and its CDI services are enabled by default. Methods on the returned `EmbeddedIpfs` object follow the upstream Nabu API. [Public compatibility contract](designs/public-contract.md)

#### Connect two local nodes

Create `src/main/java/org/acme/PeersResource.java` to read a node's listening multiaddress and dial that address from another node.

```java
package org.acme;

import java.util.concurrent.CompletionStage;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import io.quarkiverse.ipfs.runtime.SwarmService;

@Path("/peers")
@Produces(MediaType.TEXT_PLAIN)
public class PeersResource {
    @Inject
    SwarmService swarm;

    @GET
    @Path("/address")
    public String address() {
        return swarm.getSwarmAddresses().getFirst();
    }

    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    public CompletionStage<Response> connect(String address) {
        return swarm.connect(address.strip()).thenApply(ignored -> Response.noContent().build());
    }
}
```

Stop dev mode and run `mvn package`. Run each command in a separate terminal. The default swarm configuration gives each node its own loopback port, and the two storage paths allow the commands to work with `FILE` storage as well. Let each node generate its own identity.

```sh
java "-Dquarkus.http.host=127.0.0.1" "-Dquarkus.http.port=8080" "-Dquarkus.ipfs.storage-path=./var/ipfs-a" -jar target/quarkus-app/quarkus-run.jar
java "-Dquarkus.http.host=127.0.0.1" "-Dquarkus.http.port=8081" "-Dquarkus.ipfs.storage-path=./var/ipfs-b" -jar target/quarkus-app/quarkus-run.jar
```

Read the multiaddress from the node on port `8080`. Replace `MULTIADDRESS` with the entire response, including `/p2p/<PeerID>`, and send it to the node on port `8081`. The POST to `/peers` returns HTTP `204`. With Bitswap enabled by default, you can now store a block on the first node and fetch it from the second. Replace `CID` with the response to `POST /blocks`. Use `curl.exe` in PowerShell.

```sh
curl -fsS http://127.0.0.1:8080/peers/address
curl -fsS -i -H 'Content-Type: text/plain' --data-binary 'MULTIADDRESS' http://127.0.0.1:8081/peers
curl -fsS -H 'Content-Type: application/octet-stream' --data-binary 'hello from node A' http://127.0.0.1:8080/blocks
curl -fsS http://127.0.0.1:8081/blocks/CID
```

The GET returns `hello from node A`. Stop both instances before starting the Kubo example on port `8080`.

### External Kubo node with `KuboClient`

Set `quarkus.ipfs.kubo.enabled=true` at build time to inject `KuboClient`. Set `quarkus.ipfs.kubo.api-url` to the Kubo RPC base URL, which defaults to `http://127.0.0.1:5001`. The client also works with `quarkus.ipfs.enabled=false`.

| Method | Result and use |
| --- | --- |
| `getBlock(cid)` | Returns the bytes of one block as `byte[]` through Kubo's `block/get` RPC. |
| `addFile(input, pin)` | Streams one file to Kubo and returns its root CID as a `String`. Set `pin` to `true` to retain it during Kubo garbage collection. |
| `writeFile(cid, output)` | Streams a UnixFS file through Kubo's `cat` RPC and returns the byte count as a `Long`. On failure, the output can contain partial data. |
| `listDirectory(cid)` | Returns a `List<KuboClient.DirectoryEntry>` in Kubo's listing order. Each direct entry exposes `name()` and `cid()`. |

Keep streams open until the future completes and close them in the caller. When an HTTP failure is reported as `KuboClient.KuboRequestException`, use `statusCode()` to read the HTTP status. [Kubo authentication, TLS, and RPC configuration](modules/ROOT/pages/index.adoc)

#### Upload and download a file through Kubo

Use a running local Kubo daemon, or start a disposable one with Docker. This command runs the daemon offline and maps the RPC port to loopback. Wait for `Daemon is ready`. [Kubo Docker guide](https://docs.ipfs.tech/install/run-ipfs-inside-docker/)

```sh
docker run --rm --name quickstart-kubo -p 127.0.0.1:5001:5001 --entrypoint sh ipfs/kubo:v0.43.1 -ec 'ipfs init --profile=test && ipfs config Addresses.API /ip4/0.0.0.0/tcp/5001 && exec ipfs daemon --offline'
```

Add the following settings to `src/main/resources/application.properties` before starting the example. Keep the embedded node enabled if you added the block, IPNS, or peer resources.

```properties
quarkus.ipfs.kubo.enabled=true
quarkus.ipfs.kubo.api-url=http://127.0.0.1:5001
```

Create `src/main/java/org/acme/KuboFilesResource.java`. The resource passes the HTTP request and response streams to `KuboClient`. `@Blocking` lets the resource wait for the futures on a worker thread while Quarkus manages the lifetime of the HTTP streams.

```java
package org.acme;

import java.io.InputStream;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.StreamingOutput;

import io.quarkiverse.ipfs.runtime.KuboClient;
import io.smallrye.common.annotation.Blocking;

@Path("/kubo/files")
public class KuboFilesResource {
    @Inject
    KuboClient kubo;

    @POST
    @Blocking
    @Consumes(MediaType.APPLICATION_OCTET_STREAM)
    @Produces(MediaType.TEXT_PLAIN)
    public String upload(InputStream input) {
        return kubo.addFile(input, true).join();
    }

    @GET
    @Blocking
    @Path("/{cid}")
    @Produces(MediaType.APPLICATION_OCTET_STREAM)
    public StreamingOutput download(@PathParam("cid") String cid) {
        return output -> kubo.writeFile(cid, output).join();
    }
}
```

Start `mvn quarkus:dev` and use a local file named `notes.txt`. Replace `CID` with the upload response. Use `curl.exe` in PowerShell.

```sh
curl -fsS -H 'Content-Type: application/octet-stream' --data-binary '@notes.txt' http://localhost:8080/kubo/files
curl -fsS -o notes-from-kubo.txt http://localhost:8080/kubo/files/CID
```

`notes-from-kubo.txt` contains the same bytes as `notes.txt`. Kubo pins the file on upload because the resource passes `true` to `addFile`. If you started the container for this example, stop it with `docker stop quickstart-kubo`.
