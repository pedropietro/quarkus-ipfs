# Início rápido do Quarkus IPFS

[English](quickstart.md) · [README do projeto](../README.pt-BR.md)

Instale o Quarkus IPFS em uma aplicação Maven, armazene um bloco no nó IPFS embutido e recupere-o pelo identificador de conteúdo (CID). O nó faz parte da aplicação Quarkus e inicia automaticamente no modo de desenvolvimento. O exemplo exige Java 21 ou superior, Maven e `curl`. Ele funciona sem Docker e sem um daemon do Kubo.

## Instale a extensão

O exemplo usa Quarkus IPFS `1.0.0` com o BOM do Quarkus `4.0.0`. Confira se a versão da extensão está disponível no [Maven Central](https://central.sonatype.com/artifact/io.github.pedropietro/quarkus-ipfs). Para usar uma compilação local, siga primeiro os passos de [Instalação a partir do código-fonte](#instalação-a-partir-do-código-fonte).

Para criar uma aplicação, crie um diretório `ipfs-quickstart` e salve nele o `pom.xml` abaixo. Se você já tem uma aplicação Maven com o BOM do Quarkus `4.0.0`, adicione a dependência `quarkus-ipfs` e inclua `quarkus-rest` se ela ainda estiver ausente.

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

O JitPack fornece as dependências transitivas do libp2p. A extensão já declara esse repositório. Se a configuração do Maven ignorar os repositórios declarados pelas dependências, adicione a entrada do JitPack à seção `<repositories>` do POM da aplicação, como no exemplo acima.

## Crie um recurso REST

Crie `src/main/java/org/acme/BlocksResource.java`. O CDI injeta `BlockService`. `POST /blocks` armazena os bytes brutos e devolve o CID como texto. `GET /blocks/{cid}` retorna os bytes associados ao CID.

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

## Execute e teste

Execute este comando no diretório que contém o `pom.xml` da aplicação.

```sh
mvn quarkus:dev
```

Quando o Quarkus estiver escutando na porta `8080`, abra outro terminal. Envie um bloco e passe o CID retornado à requisição GET.

```sh
cid=$(curl -fsS -H 'Content-Type: application/octet-stream' \
  --data-binary 'hello ipfs' http://localhost:8080/blocks)
curl -fsS "http://localhost:8080/blocks/$cid"
```

No PowerShell, use `curl.exe`.

```powershell
$cid = curl.exe -fsS -H 'Content-Type: application/octet-stream' --data-binary 'hello ipfs' http://localhost:8080/blocks
curl.exe -fsS "http://localhost:8080/blocks/$cid"
```

A resposta do GET é `hello ipfs`. O armazenamento padrão `RAM` é limpo quando o nó reinicia, inclusive durante um recarregamento automático do Quarkus.

Para testar a aplicação empacotada para a JVM, pare o modo de desenvolvimento e execute os comandos abaixo no mesmo diretório. As mesmas requisições HTTP funcionam com a aplicação empacotada.

```sh
mvn package
java -jar target/quarkus-app/quarkus-run.jar
```

## Preserve os blocos entre reinicializações

Adicione estas configurações a `src/main/resources/application.properties` para armazenar blocos em um diretório dedicado com permissão de escrita.

```properties
quarkus.ipfs.storage-type=FILE
quarkus.ipfs.storage-path=./var/ipfs
```

Pare e execute `mvn quarkus:dev` novamente, depois repita as duas requisições para armazenar e ler um bloco com `FILE` habilitado. Guarde o CID, reinicie a aplicação a partir do mesmo diretório e repita somente o GET para verificar que o bloco foi preservado. Para empacotar a aplicação, defina `storage-type` na compilação. Defina `storage-path` em tempo de execução de modo que ele aponte para o mesmo volume a cada reinicialização.

## Instalação a partir do código-fonte

Use o Git e o Maven Wrapper da extensão para instalar a versão `1.0.0` no seu repositório Maven local. A compilação baixa e verifica o código-fonte da revisão do Nabu fixada pelo projeto.

```sh
git clone --branch v1.0.0 https://github.com/pedropietro/quarkus-ipfs.git
cd quarkus-ipfs
./mvnw -B -pl deployment -am install -DskipTests
```

No Windows, use `.\mvnw.cmd` no lugar de `./mvnw`. Volte ao diretório da aplicação e use as mesmas coordenadas e a mesma versão da dependência do exemplo.

## Use as APIs CDI

Injete os serviços do pacote `io.quarkiverse.ipfs.runtime` da mesma forma que `BlockService` no exemplo REST. Para métodos que retornam `CompletableFuture<T>`, as tabelas mostram o valor `T` obtido na conclusão. As operações de bloco, DAG, IPNS e Kubo usam um executor gerenciado fora da transação JTA do chamador.

### Blocos com `BlockService`

| Método | Resultado e uso |
| --- | --- |
| `put(data, codec)` | Armazena os bytes com o `Cid.Codec` especificado e retorna um `Cid`. |
| `get(cid)` | Retorna o bloco como `byte[]`. Consulta primeiro o armazenamento local e, com Bitswap habilitado, pode buscar e armazenar um bloco ausente a partir de outro nó. |
| `getLocal(cid)` | Retorna `Optional<byte[]>`. Um optional vazio indica que o bloco está ausente do armazenamento local. |
| `has(cid)` | Retorna um `Boolean` que indica se o bloco está disponível localmente. |
| `listAll()` | Retorna uma `List<Cid>` dos blocos armazenados localmente. |
| `remove(cid)` | Remove o bloco local e retorna um `Boolean` que indica se ele foi removido. Arquivos e diretórios que referenciam o bloco podem ficar ilegíveis. |

Um CID inválido faz o future falhar com `IllegalArgumentException`. Em `get`, a ausência do bloco causa `NoSuchElementException` e uma falha na busca via Bitswap causa `BlockService.BlockFetchException`.

### Arquivos e diretórios UnixFS com `DagService`

| Método | Resultado e uso |
| --- | --- |
| `addFile(InputStream)` | Importa um arquivo e retorna o CID da raiz como `String`. O CID identifica os bytes do arquivo. |
| `addFileWithSize(InputStream)` | Importa um arquivo e retorna um `DirectoryLink` para uso em um diretório HAMT. |
| `getFile(cid)` | Lê todo o arquivo UnixFS em memória e retorna `byte[]`. |
| `writeFile(cid, output)` | Transmite o arquivo para um `OutputStream` e retorna a quantidade de bytes como `Long`. Em caso de falha, o destino pode conter dados parciais. |
| `makeDirectory(entries)` | Cria um diretório plano a partir de um `Map<String, String>` de nomes para CIDs existentes e retorna o CID do diretório como `String`. |
| `makeHamtDirectory(entries)` e `makeHamtDirectory(entries, fanout)` | Criam um diretório particionado a partir de um `Map<String, DirectoryLink>` e retornam o CID da raiz como `String`. |
| `makeHamtDirectoryWithSize(entries)` e `makeHamtDirectoryWithSize(entries, fanout)` | Criam um diretório particionado e retornam seu `DirectoryLink` para uso em um diretório HAMT pai. |
| `listDirectory(dirCid)` | Retorna uma `List<String>` com os nomes das entradas diretas na ordem em que foram codificadas no diretório. |
| `listDirectoryEntries(dirCid)` | Retorna uma `List<DirectoryEntry>` com os nomes e CIDs das entradas diretas na mesma ordem. |
| `findDirectoryEntry(dirCid, name)` | Retorna `Optional<DirectoryEntry>` para o nome exato. A ausência do nome retorna um optional vazio. A falta de um bloco necessário faz o future falhar. |

`DirectoryLink` expõe `cid()` e `tsize()`, o tamanho acumulado do DAG em bytes. `DirectoryEntry` expõe `name()` e `cid()`. O fanout padrão de um HAMT é `256`. Um fanout explícito deve ser uma potência de dois entre `8` e `1024`. A listagem e a busca funcionam em diretórios planos e HAMT e compartilham o prazo configurado em `quarkus.ipfs.directory-listing-timeout`.

A sobrecarga depreciada `addFile(String, InputStream)` ignora o nome. Para armazenar um nome, vincule o CID importado em um diretório.

Com um `DagService dag` injetado, este exemplo importa `notes.txt`, localiza-o pelo nome em um diretório HAMT e grava uma cópia em disco por streaming. Use o trecho em um método bloqueante que trate `IOException`. Ele usa `java.nio.file.Files`, `java.nio.file.Path` e `java.util.Map`. O chamador fecha cada stream depois que o future é concluído.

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

### Nomes mutáveis com `IpnsService`

| Método | Resultado e uso |
| --- | --- |
| `getLocalIpnsName()` | Retorna o nome IPNS local como um Peer ID em base58 do tipo `String`. |
| `publish(value, sequence, hoursTtl)` | Publica um valor assinado, como `/ipfs/<CID>`, sob o nome local e retorna como `Integer` o número de nós da DHT que o receberam. Incremente `sequence` a cada atualização. O registro expira após `hoursTtl` horas. |
| `resolve(peerIdBase58, minResults)` | Retorna o valor `String` com a maior sequência entre os registros válidos encontrados. `minResults` é a quantidade de registros válidos que a busca tenta reunir. O future falha se o prazo expirar ou se nenhum registro válido for encontrado. |

Configure `quarkus.ipfs.bootstrap-addresses` para participar da DHT e compartilhar registros com outros nós. Reutilize a identidade do nó para conservar o mesmo nome IPNS entre reinicializações. [Referência de configuração](modules/ROOT/pages/config-reference.adoc)

#### Publique e resolva um nome IPNS localmente

Crie `src/main/java/org/acme/NamesResource.java`. A publicação assina um caminho como `/ipfs/<CID>` com a identidade do nó. O endpoint GET resolve o Peer ID do publicador em base58.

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

Execute a aplicação no modo de desenvolvimento. Armazene um bloco, substitua `CID` pela primeira resposta e substitua `PEER_ID` pelo corpo da resposta da publicação. No PowerShell, use `curl.exe`.

```sh
curl -fsS -H 'Content-Type: application/octet-stream' --data-binary 'hello ipfs' http://localhost:8080/blocks
curl -fsS -i -H 'Content-Type: text/plain' --data-binary '/ipfs/CID' http://localhost:8080/names/1
curl -fsS http://localhost:8080/names/PEER_ID
```

O GET retorna o caminho `/ipfs/<CID>` publicado. Com a lista padrão de bootstrap vazia, `X-IPNS-Replicas` pode ser `0`, pois o nó publicador armazena o registro assinado localmente. Mantenha a mesma instância da aplicação em execução para resolver o nome. Para apontá-lo para outro CID, envie o novo caminho a `POST /names/2` e resolva o mesmo Peer ID novamente.

#### Resolva um nome IPNS a partir de outro nó

Use a aplicação com `BlocksResource` e `NamesResource` em dois nós embutidos. O nó que resolve o nome usa o multiendereço do publicador para fazer bootstrap. A DHT WAN do Nabu filtra endereços de loopback e endereços IPv4 privados ao rotear consultas. Por isso, o exemplo usa `192.0.2.0/24`, uma sub-rede reservada para documentação, em uma rede Docker isolada. [Redes internas do Docker](https://docs.docker.com/reference/cli/docker/network/create) · [Endereços IPv4 para documentação](https://www.rfc-editor.org/rfc/rfc5737.html)

No diretório da aplicação, empacote o JAR e inicie o publicador. No Windows, execute os comandos no PowerShell com o Docker em modo de contêineres Linux. Aguarde o Quarkus exibir `Listening on` em `docker logs quickstart-ipns-publisher`.

```sh
mvn package
docker network create --internal --subnet 192.0.2.0/24 quickstart-ipns
docker run --rm -d --name quickstart-ipns-publisher --network quickstart-ipns --ip 192.0.2.2 --mount "type=bind,source=${PWD}/target/quarkus-app,target=/app,readonly" --workdir /tmp -e QUARKUS_HTTP_HOST=127.0.0.1 -e QUARKUS_IPFS_SWARM_ADDRESSES=/ip4/192.0.2.2/tcp/4001 --entrypoint java quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25 -jar /app/quarkus-run.jar
```

Armazene um bloco no publicador e substitua `CID` pelo identificador retornado na primeira requisição. Guarde a resposta da publicação, que contém o Peer ID do publicador em base58.

```sh
docker exec quickstart-ipns-publisher curl -fsS -H 'Content-Type: application/octet-stream' --data-binary 'hello from the publisher' http://127.0.0.1:8080/blocks
docker exec quickstart-ipns-publisher curl -fsS -H 'Content-Type: text/plain' --data-binary '/ipfs/CID' http://127.0.0.1:8080/names/1
```

Substitua `PEER_ID` pela resposta da publicação nos dois comandos abaixo. `QUARKUS_IPFS_BOOTSTRAP_ADDRESSES` define `quarkus.ipfs.bootstrap-addresses` no nó que resolve o nome. No publicador, `QUARKUS_IPFS_SWARM_ADDRESSES` define o IP e a porta de escuta usados nesse multiendereço de bootstrap. Aguarde `Listening on` em `docker logs quickstart-ipns-resolver` antes de enviar o GET.

```sh
docker run --rm -d --name quickstart-ipns-resolver --network quickstart-ipns --ip 192.0.2.3 --mount "type=bind,source=${PWD}/target/quarkus-app,target=/app,readonly" --workdir /tmp -e QUARKUS_HTTP_HOST=127.0.0.1 -e QUARKUS_IPFS_SWARM_ADDRESSES=/ip4/192.0.2.3/tcp/4001 -e QUARKUS_IPFS_BOOTSTRAP_ADDRESSES=/ip4/192.0.2.2/tcp/4001/p2p/PEER_ID --entrypoint java quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25 -jar /app/quarkus-run.jar
docker exec quickstart-ipns-resolver curl -fsS --max-time 35 http://127.0.0.1:8080/names/PEER_ID
```

O segundo nó retorna o mesmo caminho `/ipfs/<CID>`. Como o registro foi publicado antes de o segundo nó iniciar, mantenha o publicador em execução para responder à consulta. Ao terminar, encerre os dois contêineres e remova a rede do exemplo.

```sh
docker stop quickstart-ipns-resolver quickstart-ipns-publisher
docker network rm quickstart-ipns
```

#### Troque nomes IPNS com o Kubo

Reutilize `BlocksResource` e `NamesResource`. O nó embutido e o Kubo trocam registros IPNS assinados pela DHT WAN. Use os endereços abaixo somente na rede Docker interna do exemplo, onde as duas implementações os aceitam para roteamento DHT. Execute os comandos no diretório da aplicação. No Windows, use o PowerShell com o Docker em modo de contêineres Linux.

Siga a configuração para JVM abaixo ou [compile e execute o Quarkus em modo nativo](#compile-e-execute-o-quarkus-em-modo-nativo). Os comandos para publicar e resolver nomes são os mesmos nos dois modos.

Para recuperar o conteúdo de um arquivo a partir do nome, veja [Publique um nome IPNS e recupere seu arquivo UnixFS](#publique-um-nome-ipns-e-recupere-seu-arquivo-unixfs).

##### Empacote a aplicação para execução na JVM

Empacote a aplicação a partir do diretório do projeto Maven.

```sh
mvn package
```

##### Inicie o Kubo e consulte seu Peer ID

Inicie o Kubo 0.43.1 como servidor DHT em uma rede Docker interna. O comando limpa a lista padrão de bootstrap e desabilita os roteadores e publicadores delegados nessa rede. Ele também permite que o Kubo envie requisições Bitswap ao peer conectado no exemplo de UnixFS. [Controle de broadcast do Kubo](https://github.com/ipfs/kubo/blob/v0.43.1/docs/config.md#internalbitswapbroadcastcontrolenable)

```sh
docker network create --internal --subnet 11.23.42.0/24 quickstart-kubo-ipns
docker run --rm -d --name quickstart-kubo-ipns-kubo --network quickstart-kubo-ipns --ip 11.23.42.3 --entrypoint sh ipfs/kubo:v0.43.1 -ec 'ipfs init --profile=server && ipfs bootstrap rm --all && ipfs config Routing.Type dhtserver && ipfs config --json Routing.DelegatedRouters [] && ipfs config --json Ipns.DelegatedPublishers [] && ipfs config --json Internal.Bitswap.BroadcastControl.Enable false && exec ipfs daemon'
```

Aguarde `Daemon is ready` em `docker logs quickstart-kubo-ipns-kubo` e consulte o Peer ID do Kubo em base58.

```sh
docker exec quickstart-kubo-ipns-kubo ipfs id '--format=<id>'
```

##### Inicie o Quarkus na JVM

Substitua `KUBO_PEER_ID` no multiendereço de bootstrap pela saída do comando. Inicie o Quarkus e aguarde `Listening on` em `docker logs quickstart-kubo-ipns-quarkus`.

```sh
docker run --rm -d --name quickstart-kubo-ipns-quarkus --network quickstart-kubo-ipns --ip 11.23.42.2 --mount "type=bind,source=${PWD}/target/quarkus-app,target=/app,readonly" --workdir /tmp -e QUARKUS_HTTP_HOST=127.0.0.1 -e QUARKUS_IPFS_SWARM_ADDRESSES=/ip4/11.23.42.2/tcp/4001 -e QUARKUS_IPFS_BOOTSTRAP_ADDRESSES=/ip4/11.23.42.3/tcp/4001/p2p/KUBO_PEER_ID --entrypoint java quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25 -jar /app/quarkus-run.jar
```

##### Compile e execute o Quarkus em modo nativo

O exemplo nativo foi validado com a extensão compilada conforme a [instalação a partir do código-fonte](#instalação-a-partir-do-código-fonte).

No diretório da aplicação Maven, use o Mandrel no Docker para gerar um executável Linux. No Windows, use o PowerShell com o Docker em modo de contêineres Linux. [Guia de compilação nativa do Quarkus](https://quarkus.io/guides/building-native-image/)

```sh
mvn package '-Dquarkus.native.enabled=true' '-Dquarkus.native.container-build=true' '-Dquarkus.native.builder-image=quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25' '-Dquarkus.native.builder-image.pull=missing'
```

O POM do exemplo gera `target/ipfs-quickstart-1.0.0-SNAPSHOT-runner`. Se você alterou o ID ou a versão do artefato, use o nome do executável gerado no comando abaixo. Siga [Inicie o Kubo e consulte seu Peer ID](#inicie-o-kubo-e-consulte-seu-peer-id) para iniciar um novo contêiner do Kubo 0.43.1.

Substitua `KUBO_PEER_ID` pelo ID retornado pelo Kubo. Execute o binário na mesma imagem Linux usada para compilá-lo. O comando de inicialização copia o binário para o diretório gravável `/tmp` do contêiner e adiciona a permissão de execução.

```sh
docker run --rm -d --name quickstart-kubo-ipns-quarkus --network quickstart-kubo-ipns --ip 11.23.42.2 --mount "type=bind,source=${PWD}/target,target=/app,readonly" --workdir /tmp -e QUARKUS_HTTP_HOST=127.0.0.1 -e QUARKUS_IPFS_RUN_BITSWAP=true -e QUARKUS_IPFS_SWARM_ADDRESSES=/ip4/11.23.42.2/tcp/4001 -e QUARKUS_IPFS_BOOTSTRAP_ADDRESSES=/ip4/11.23.42.3/tcp/4001/p2p/KUBO_PEER_ID --entrypoint sh quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25 -ec 'cp /app/ipfs-quickstart-1.0.0-SNAPSHOT-runner /tmp/quickstart-runner && chmod +x /tmp/quickstart-runner && exec /tmp/quickstart-runner'
```

Aguarde `Listening on` em `docker logs quickstart-kubo-ipns-quarkus`. Confira se a linha de inicialização contém `native` e siga os dois exemplos de publicação e resolução IPNS abaixo.

##### Publique pelo Quarkus e resolva pelo Kubo

Armazene um bloco e substitua `QUARKUS_CID` pelo CID retornado. A resposta da publicação deve mostrar `X-IPNS-Replicas: 1`. Copie o corpo da resposta como `QUARKUS_PEER_ID` para a consulta no Kubo.

```sh
docker exec quickstart-kubo-ipns-quarkus curl -fsS -H 'Content-Type: application/octet-stream' --data-binary 'hello from Quarkus' http://127.0.0.1:8080/blocks
docker exec quickstart-kubo-ipns-quarkus curl -fsS -i -H 'Content-Type: text/plain' --data-binary '/ipfs/QUARKUS_CID' http://127.0.0.1:8080/names/1
docker exec quickstart-kubo-ipns-kubo ipfs --timeout=25s name resolve --nocache /ipns/QUARKUS_PEER_ID
```

O Kubo retorna `/ipfs/QUARKUS_CID`. Com `--nocache`, o comando consulta o registro sem usar um resultado em cache. [Referência da CLI do Kubo](https://docs.ipfs.tech/reference/kubo/cli/#ipfs-name-resolve)

##### Publique pelo Kubo e resolva pelo Quarkus

Importe um arquivo no Kubo e substitua `KUBO_CID` pelo CID retornado. Publique com `--v1compat=false` para criar um registro somente V2. No GET, use o `KUBO_PEER_ID` obtido com `ipfs id`, pois `IpnsService.resolve` espera o Peer ID em base58. [Referência da CLI do Kubo](https://docs.ipfs.tech/reference/kubo/cli/#ipfs-name-publish)

```sh
docker exec quickstart-kubo-ipns-kubo sh -ec 'echo hello-from-kubo | ipfs add -Q --cid-version=1'
docker exec quickstart-kubo-ipns-kubo ipfs --timeout=25s name publish --resolve=false --v1compat=false --sequence=1 /ipfs/KUBO_CID
docker exec quickstart-kubo-ipns-quarkus curl -fsS --max-time 35 http://127.0.0.1:8080/names/KUBO_PEER_ID
```

O Quarkus retorna `/ipfs/KUBO_CID`. Ao terminar, encerre os dois contêineres e remova a rede do exemplo.

```sh
docker stop quickstart-kubo-ipns-quarkus quickstart-kubo-ipns-kubo
docker network rm quickstart-kubo-ipns
```

### Interoperabilidade UnixFS com o Kubo via Bitswap

Instale uma compilação local da extensão a partir do checkout que contém a correção do stream de resposta do Bitswap. Nesse checkout, execute o comando do Maven Wrapper descrito em [Instalação a partir do código-fonte](#instalação-a-partir-do-código-fonte). Use a versão desse checkout na dependência da aplicação.

Crie `src/main/java/org/acme/UnixFsFilesResource.java`. O POST importa um arquivo no nó embutido e retorna o CID da raiz UnixFS. O GET recupera o arquivo por streaming a partir do CID. O `DagService` usa Bitswap para buscar os blocos ausentes no Kubo conectado. O Quarkus gerencia os streams HTTP, e `@Blocking` permite aguardar cada transferência em uma thread de trabalho.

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

Para executar na JVM, siga as etapas de [Empacote a aplicação para execução na JVM](#empacote-a-aplicação-para-execução-na-jvm) até [Inicie o Quarkus na JVM](#inicie-o-quarkus-na-jvm). Mantenha `quarkus.ipfs.run-bitswap=true`, o valor padrão. Para executar em modo nativo, siga [Compile e execute o Quarkus em modo nativo](#compile-e-execute-o-quarkus-em-modo-nativo) e volte aqui após iniciar os dois contêineres. Cada transferência usa um arquivo de 640 KiB para exercitar a busca da raiz UnixFS e dos blocos de dados.

#### Importe pelo Kubo e recupere pelo Quarkus

Crie um arquivo no Kubo e importe-o como UnixFS. Substitua `KUBO_CID` pelo CID da raiz retornado. O GET grava em disco o arquivo reconstituído no contêiner do Quarkus.

```sh
docker exec quickstart-kubo-ipns-kubo dd if=/dev/urandom of=/tmp/from-kubo.bin bs=1024 count=640
docker exec quickstart-kubo-ipns-kubo ipfs add -Q --cid-version=1 --raw-leaves=true --chunker=size-262144 /tmp/from-kubo.bin
docker exec quickstart-kubo-ipns-quarkus curl -fsS --max-time 60 --output /tmp/from-kubo.bin http://127.0.0.1:8080/unixfs/files/KUBO_CID
docker exec quickstart-kubo-ipns-kubo sha256sum /tmp/from-kubo.bin
docker exec quickstart-kubo-ipns-quarkus sha256sum /tmp/from-kubo.bin
docker exec quickstart-kubo-ipns-kubo ipfs bitswap stat
```

Os dois valores SHA-256 devem ser iguais. As estatísticas de Bitswap no Kubo mostram o número de blocos enviados.

#### Importe pelo Quarkus e recupere pelo Kubo

Crie e importe um arquivo diferente dentro do contêiner do Quarkus. Substitua `QUARKUS_CID` pelo CID da raiz retornado. O `ipfs cat` busca a raiz e os blocos de dados via Bitswap e reconstitui o arquivo no contêiner do Kubo.

```sh
docker exec quickstart-kubo-ipns-quarkus dd if=/dev/urandom of=/tmp/from-quarkus.bin bs=1024 count=640
docker exec quickstart-kubo-ipns-quarkus curl -fsS --max-time 60 -H 'Content-Type: application/octet-stream' --data-binary '@/tmp/from-quarkus.bin' http://127.0.0.1:8080/unixfs/files
docker exec quickstart-kubo-ipns-kubo sh -ec 'ipfs --timeout=60s cat /ipfs/QUARKUS_CID > /tmp/from-quarkus.bin'
docker exec quickstart-kubo-ipns-quarkus sha256sum /tmp/from-quarkus.bin
docker exec quickstart-kubo-ipns-kubo sha256sum /tmp/from-quarkus.bin
docker exec quickstart-kubo-ipns-kubo ipfs bitswap stat
```

Os dois valores SHA-256 devem ser iguais. As estatísticas de Bitswap no Kubo mostram o número de blocos recebidos. Ao terminar, encerre os dois contêineres e remova a rede.

```sh
docker stop quickstart-kubo-ipns-quarkus quickstart-kubo-ipns-kubo
docker network rm quickstart-kubo-ipns
```

#### Publique um nome IPNS e recupere seu arquivo UnixFS

Use o `NamesResource` do [exemplo de IPNS](#publique-e-resolva-um-nome-ipns-localmente) e o `UnixFsFilesResource` desta seção. Siga [Compile e execute o Quarkus em modo nativo](#compile-e-execute-o-quarkus-em-modo-nativo) para iniciar contêineres novos do Quarkus e do Kubo 0.43.1 e depois volte aqui. A sequência 1 pressupõe um nome IPNS novo em cada nó.

Em cada sentido, importe um arquivo diferente de 640 KiB apenas no nó publicador. A resolução retorna primeiro o caminho `/ipfs/<CID>`. Use esse resultado para buscar os blocos do arquivo via Bitswap. Anote os contadores do Kubo antes da primeira transferência.

```sh
docker exec quickstart-kubo-ipns-kubo ipfs bitswap stat --enc=json
```

##### Publique pelo Quarkus nativo e recupere pelo Kubo

Crie e importe o arquivo no contêiner do Quarkus. Guarde o CID da raiz retornado pelo POST como `QUARKUS_CID`.

```sh
docker exec quickstart-kubo-ipns-quarkus dd if=/dev/urandom of=/tmp/ipns-from-quarkus.bin bs=1024 count=640
docker exec quickstart-kubo-ipns-quarkus curl -fsS --max-time 60 -H 'Content-Type: application/octet-stream' --data-binary '@/tmp/ipns-from-quarkus.bin' http://127.0.0.1:8080/unixfs/files
```

Publique `/ipfs/QUARKUS_CID` com a sequência 1. Confira o cabeçalho `X-IPNS-Replicas: 1` e guarde o corpo da resposta como `QUARKUS_PEER_ID`.

```sh
docker exec quickstart-kubo-ipns-quarkus curl -fsS -i -H 'Content-Type: text/plain' --data-binary '/ipfs/QUARKUS_CID' http://127.0.0.1:8080/names/1
```

Substitua `QUARKUS_PEER_ID` pelo Peer ID em base58. O Kubo deve resolver esse nome para o caminho `/ipfs/QUARKUS_CID` publicado.

```sh
docker exec quickstart-kubo-ipns-kubo ipfs --timeout=25s name resolve --nocache /ipns/QUARKUS_PEER_ID
```

Substitua `RESOLVED_PATH` pelo caminho completo `/ipfs/<CID>` retornado pelo comando anterior. Os valores SHA-256 devem coincidir, e o contador `BlocksReceived` do Kubo deve aumentar.

```sh
docker exec quickstart-kubo-ipns-kubo sh -ec 'ipfs --timeout=60s cat RESOLVED_PATH > /tmp/ipns-from-quarkus.bin'
docker exec quickstart-kubo-ipns-quarkus sha256sum /tmp/ipns-from-quarkus.bin
docker exec quickstart-kubo-ipns-kubo sha256sum /tmp/ipns-from-quarkus.bin
docker exec quickstart-kubo-ipns-kubo ipfs bitswap stat --enc=json
```

##### Publique pelo Kubo e recupere pelo Quarkus nativo

Crie e importe outro arquivo no Kubo. Guarde o CID da raiz retornado por `ipfs add` como `KUBO_CID`.

```sh
docker exec quickstart-kubo-ipns-kubo dd if=/dev/urandom of=/tmp/ipns-from-kubo.bin bs=1024 count=640
docker exec quickstart-kubo-ipns-kubo ipfs add -Q --cid-version=1 --raw-leaves=true --chunker=size-262144 /tmp/ipns-from-kubo.bin
```

Substitua `KUBO_CID` e publique um registro somente V2. No GET, use o `KUBO_PEER_ID` em base58, obtido com `ipfs id`. O Quarkus deve resolver o nome para `/ipfs/KUBO_CID`.

```sh
docker exec quickstart-kubo-ipns-kubo ipfs --timeout=25s name publish --resolve=false --v1compat=false --sequence=1 /ipfs/KUBO_CID
docker exec quickstart-kubo-ipns-quarkus curl -fsS --max-time 35 http://127.0.0.1:8080/names/KUBO_PEER_ID
```

Substitua `RESOLVED_CID` apenas pelo CID dessa resposta. Os valores SHA-256 devem coincidir, e o contador `BlocksSent` do Kubo deve aumentar.

```sh
docker exec quickstart-kubo-ipns-quarkus curl -fsS --max-time 60 --output /tmp/ipns-from-kubo.bin http://127.0.0.1:8080/unixfs/files/RESOLVED_CID
docker exec quickstart-kubo-ipns-kubo sha256sum /tmp/ipns-from-kubo.bin
docker exec quickstart-kubo-ipns-quarkus sha256sum /tmp/ipns-from-kubo.bin
docker exec quickstart-kubo-ipns-kubo ipfs bitswap stat --enc=json
```

Encerre os dois contêineres e remova a rede quando terminar.

```sh
docker stop quickstart-kubo-ipns-quarkus quickstart-kubo-ipns-kubo
docker network rm quickstart-kubo-ipns
```

### Conexões com outros nós e identidade local

| Método | Resultado e uso |
| --- | --- |
| `SwarmService.connect(multiaddress)` | Conecta a um nó remoto pelo multiendereço, como `/ip4/127.0.0.1/tcp/4001/p2p/<PeerID>`. O `CompletableFuture<Void>` é concluído quando a conexão é estabelecida. |
| `SwarmService.disconnect(peerIdBase58)` | Encerra as conexões com o nó identificado pelo Peer ID em base58 e retorna um `CompletableFuture<Void>`. |
| `SwarmService.listPeers()` | Retorna, como `List<String>`, os Peer IDs distintos em base58 presentes nos multiendereços remotos das conexões ativas. |
| `SwarmService.getSwarmAddresses()` | Retorna os multiendereços em que o nó local escuta como `List<String>`. |
| `SwarmService.getLocalPeerId()` | Retorna o Peer ID local em base58 como `String`. |
| `IpfsNodeInfo.getPeerId()` | Retorna a identidade local como um `PeerId` do libp2p. |
| `IpfsNodeInfo.getPeerIdBase58()` | Retorna o mesmo Peer ID em base58 como `String`. |
| `IpfsNodeInfo.getPrivateKey()` | Retorna a chave privada do nó como uma `PrivKey` do libp2p. Trate esse valor como um segredo. |
| `IpfsClient.getNode()` | Retorna a mesma instância de `org.peergos.EmbeddedIpfs` que o CDI pode injetar diretamente. |

O nó embutido e seus serviços CDI vêm habilitados por padrão. Os métodos do objeto `EmbeddedIpfs` retornado seguem a API do Nabu. [Contrato público de compatibilidade](designs/public-contract.md)

#### Conecte dois nós locais

Crie `src/main/java/org/acme/PeersResource.java` para ler o multiendereço de escuta de um nó e conectar-se a ele a partir de outro nó.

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

Pare o modo de desenvolvimento e execute `mvn package`. Execute cada comando em um terminal separado. Com a configuração padrão do swarm, cada nó escuta em sua própria porta de loopback. Os dois caminhos de armazenamento permitem executar os comandos também com `FILE`. Deixe que cada nó gere sua própria identidade.

```sh
java "-Dquarkus.http.host=127.0.0.1" "-Dquarkus.http.port=8080" "-Dquarkus.ipfs.storage-path=./var/ipfs-a" -jar target/quarkus-app/quarkus-run.jar
java "-Dquarkus.http.host=127.0.0.1" "-Dquarkus.http.port=8081" "-Dquarkus.ipfs.storage-path=./var/ipfs-b" -jar target/quarkus-app/quarkus-run.jar
```

Leia o multiendereço do nó na porta `8080`. Substitua `MULTIADDRESS` pela resposta completa, incluindo `/p2p/<PeerID>`, e envie-o ao nó na porta `8081`. O POST para `/peers` retorna HTTP `204`. Com o Bitswap habilitado por padrão, você já pode armazenar um bloco no primeiro nó e recuperá-lo pelo segundo. Substitua `CID` pela resposta ao `POST /blocks`. No PowerShell, use `curl.exe`.

```sh
curl -fsS http://127.0.0.1:8080/peers/address
curl -fsS -i -H 'Content-Type: text/plain' --data-binary 'MULTIADDRESS' http://127.0.0.1:8081/peers
curl -fsS -H 'Content-Type: application/octet-stream' --data-binary 'hello from node A' http://127.0.0.1:8080/blocks
curl -fsS http://127.0.0.1:8081/blocks/CID
```

O GET retorna `hello from node A`. Encerre as duas instâncias antes de iniciar o exemplo do Kubo na porta `8080`.

### Nó Kubo externo com `KuboClient`

Defina `quarkus.ipfs.kubo.enabled=true` no build para injetar `KuboClient`. Configure `quarkus.ipfs.kubo.api-url` com a URL base da RPC do Kubo, cujo padrão é `http://127.0.0.1:5001`. O cliente também funciona com `quarkus.ipfs.enabled=false`.

| Método | Resultado e uso |
| --- | --- |
| `getBlock(cid)` | Retorna os bytes de um bloco como `byte[]` pela RPC `block/get` do Kubo. |
| `addFile(input, pin)` | Envia um arquivo ao Kubo por streaming e retorna o CID da raiz como `String`. Use `pin=true` para que o Kubo preserve o arquivo durante a coleta de lixo. |
| `writeFile(cid, output)` | Transmite um arquivo UnixFS pela RPC `cat` do Kubo e retorna a quantidade de bytes como `Long`. Em caso de falha, o destino pode conter dados parciais. |
| `listDirectory(cid)` | Retorna uma `List<KuboClient.DirectoryEntry>` na ordem da listagem do Kubo. Cada entrada direta expõe `name()` e `cid()`. |

Mantenha os streams abertos até a conclusão do future e feche-os no chamador. Quando uma falha HTTP for reportada como `KuboClient.KuboRequestException`, use `statusCode()` para obter o status HTTP. [Autenticação, TLS e configuração da RPC do Kubo](modules/ROOT/pages/index.adoc)

#### Envie e recupere um arquivo pelo Kubo

Use um daemon Kubo local em execução ou inicie um contêiner temporário com Docker. O comando executa o daemon em modo offline e expõe a porta da RPC em loopback. Aguarde a mensagem `Daemon is ready`. [Guia do Kubo no Docker](https://docs.ipfs.tech/install/run-ipfs-inside-docker/)

```sh
docker run --rm --name quickstart-kubo -p 127.0.0.1:5001:5001 --entrypoint sh ipfs/kubo:v0.43.1 -ec 'ipfs init --profile=test && ipfs config Addresses.API /ip4/0.0.0.0/tcp/5001 && exec ipfs daemon --offline'
```

Adicione as configurações abaixo a `src/main/resources/application.properties` antes de iniciar o exemplo. Mantenha o nó embutido habilitado se você adicionou os recursos de blocos, IPNS ou conexões.

```properties
quarkus.ipfs.kubo.enabled=true
quarkus.ipfs.kubo.api-url=http://127.0.0.1:5001
```

Crie `src/main/java/org/acme/KuboFilesResource.java`. O recurso passa os streams da requisição e da resposta HTTP ao `KuboClient`. Com `@Blocking`, o recurso aguarda os futures em uma thread de trabalho e o Quarkus gerencia o ciclo de vida dos streams HTTP.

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

Inicie `mvn quarkus:dev` e use um arquivo local chamado `notes.txt`. Substitua `CID` pela resposta do envio. No PowerShell, use `curl.exe`.

```sh
curl -fsS -H 'Content-Type: application/octet-stream' --data-binary '@notes.txt' http://localhost:8080/kubo/files
curl -fsS -o notes-from-kubo.txt http://localhost:8080/kubo/files/CID
```

O arquivo `notes-from-kubo.txt` contém os mesmos bytes de `notes.txt`. O Kubo fixa o arquivo durante o envio porque o recurso passa `true` a `addFile`. Se você iniciou o contêiner para este exemplo, encerre-o com `docker stop quickstart-kubo`.
