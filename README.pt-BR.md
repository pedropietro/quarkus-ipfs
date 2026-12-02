# Quarkus IPFS

[English](README.md) · **Português (Brasil)**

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

[Logo do Nabu](https://github.com/Peergos/nabu/blob/d2454c9af6e05e15d703ef394687857aab2432a9/README.md) · [Logo do Quarkus](https://github.com/quarkusio/quarkus#readme) · [Logo do IPFS](https://github.com/ipfs-inactive/logo/blob/26a8332e2b1dc7e711561bc03f2e39e0c99e76f6/index.md) ([CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/))

Quarkus IPFS incorpora um nó Peergos Nabu em uma aplicação Quarkus. Injete serviços via CDI para armazenar e recuperar blocos por CID, gerenciar conexões com outros nós e trabalhar com DAGs e IPNS. A extensão é experimental.

Consulte o [contrato público de compatibilidade](docs/designs/public-contract.md) para as APIs CDI, a configuração e a fronteira com o Nabu.

## 1.0.0

- O contrato público de compatibilidade cobre as APIs CDI, as chaves de configuração e os tipos do Nabu e do IPFS expostos pela extensão.
- A suíte de atualização verifica se reabrir um volume `FILE` gravado pela v0.18.0 com a mesma chave preserva o Peer ID, os bytes e os CIDs de arquivos e diretórios planos e HAMT em JVM e nativo.
- O [guia de migração](docs/modules/ROOT/pages/migration-1.0.0.adoc) descreve a validação e o rollback.

## 0.18.0

- `DagService.addFileWithSize` e `makeHamtDirectoryWithSize` devolvem um `DirectoryLink` com o CID e o tamanho cumulativo do DAG (`Tsize`) para usar em um diretório pai.
- A suíte de integração verifica se uma falha de escrita em um subshard mantém a raiz ausente, se a nova tentativa reproduz o CID da gravação limpa e se o diretório reabre no mesmo volume `FILE` com Bitswap desligado.
- O consumidor Maven independente compõe um HAMT aninhado com CID repetido de um arquivo multibloco e confere o resultado no Kubo com `ipfs ls`, `ipfs resolve` e `ipfs dag get`.

## 0.17.0

- `DagService.makeHamtDirectory` grava diretórios UnixFS HAMT, inclusive diretórios vazios. Cada entrada informa o CID alvo e o tamanho cumulativo do DAG (`Tsize`). O fanout padrão é 256.
- A suíte de interoperabilidade verifica a listagem e a resolução no Kubo dos diretórios gravados pelo nó embutido. O consumidor Maven independente executa as mesmas verificações com cache vazio em JVM e nativo.

## 0.16.0

- O `DagService.findDirectoryEntry` busca uma entrada direta pelo nome exato em diretórios planos e HAMT. Devolve um `Optional` vazio para um nome ausente e falha se faltar um shard necessário.
- Listagem e busca compartilham o prazo configurado por `quarkus.ipfs.directory-listing-timeout` (30 segundos por padrão). O cancelamento impede novas buscas de shards.
- A suíte de integração verifica a listagem e a busca após reiniciar com o mesmo armazenamento `FILE` e o provedor Bitswap desligado. O consumidor publicado compara os resultados HAMT com `ipfs ls` e `ipfs resolve` em JVM e nativo.

## 0.15.0

- O `DagService` lista os nomes e CIDs das entradas diretas de diretórios UnixFS particionados. Ele percorre os shards HAMT sem buscar os blocos das entradas nomeadas e mantém a leitura dos CIDs legados.
- O consumidor da versão publicada compara nomes Unicode e CIDs com `ipfs ls` em vários níveis de shards HAMT. Ele também testa HTTP 413 e cancelamento via Nginx HTTPS com a fonte do upload pausada e uma transferência concorrente.

## 0.14.0

- O cliente Kubo fecha a conexão HTTP/1.x quando um HTTP 413 antecipado ou um cancelamento interrompe um upload que ainda usa a conexão. A fonte continua sob responsabilidade do chamador.
- O consumidor da versão publicada testa os dois casos via HTTPS autenticado, em JVM e nativo, com caches Maven vazios separados. Ele verifica o fechamento da conexão e o sucesso de um novo upload enquanto a fonte original segue pausada.

## 0.13.0

- As operações de upload e listagem de diretórios no Kubo só retornam o CID ou a listagem após verificar a resposta HTTP completa. Os testes cobrem truncamento, trailers de erro e limites de resposta.
- Os testes de integração de UnixFS verificam CIDs legados e paridade de importação com Kubo. Os testes JTA confirmam que o arquivo importado continua legível pelo CID após o rollback do banco.
- A publicação no Maven Central consulta todas as páginas do histórico do workflow e informa o ID do deployment e o comando de retomada em caso de timeout.

## 0.12.1

- Downloads pelo Kubo exigem encerramento HTTP válido, a quantidade anunciada de bytes e a ausência de trailer de erro. A falta do chunk terminal causa falha mesmo quando todos os bytes do arquivo chegam.

## 0.12.0

- Arquivos UnixFS com mais de um bloco usam a codificação DAG-PB do Kubo 0.43, inclusive o nome vazio da ligação. Os mesmos bytes recebem o mesmo CID raiz de `DagService.addFile(InputStream)` e de `KuboClient.addFile`. Um arquivo de no máximo um bloco continua sendo um bloco raw, e o CID não muda. Reimportar um arquivo de vários blocos gravado pela 0.11.0 ou anterior pode produzir um CID raiz novo. Os blocos já gravados continuam legíveis.
- `DagService.addFile(String, InputStream)` está obsoleto e ignora o nome, então o CID de conteúdo continua endereçando só os bytes. Ligue esse CID com `makeDirectory` quando o arquivo precisar de um nome.
- O trabalho de bloco, DAG, IPNS e Kubo roda em um executor gerenciado que não transporta a transação JTA do chamador. Aguardar esses futuros dentro de `@Transactional` deixa a transação do chamador na thread original.
- `KuboClient.writeFile` continua lendo um `cat` do Kubo até acumular 8 MiB. Um proxy HTTPS que termina uma transferência desse tamanho e fecha o soquete não descarta mais o restante ainda não lido. Um fechamento depois de todos os bytes anunciados ainda conclui com sucesso. Um restante maior pode se perder se o chamador for mais lento que esse buffer e o par fechar a conexão.
- Enviar a tag `v0.12.0` não publica no Maven Central. Com a tag em `main`, execute **Publish to Maven Central** manualmente a partir de `main`, com `release_tag` igual a `v0.12.0` e `deployment_id` vazio. Essa execução faz checkout da tag, roda o Build e depois assina e envia os artefatos.

## Arquitetura do nó embutido

O diagrama mostra como o nó Nabu embutido é configurado no build e inicializado pelo Quarkus. [Plano original de implementação](docs/designs/quarkus-ipfs.md#arquitetura-e-contratos)

```mermaid
flowchart LR
    D["deployment — build steps, configuração fixa e metadados nativos"]
    R["runtime — IpfsRecorder em RUNTIME_INIT"]
    A["Aplicação — beans CDI"]
    N["Nabu — nó IPFS e Peer ID"]
    S["Blockstore RAM ou FILE"]
    D -->|registra| R
    R -->|inicia e encerra| N
    R -->|seleciona| S
    A --> N
    N --> S
```

## Contratos EGM

- [Deployment](./deployment/README.md) detalha o registro dos beans, a seleção da porta de Dev Services, as métricas e a prontidão.
- [Runtime](./runtime/README.md) documenta o ciclo de vida do nó Nabu, os serviços CDI, o armazenamento `RAM` e `FILE` e o cliente Kubo.
- [Testes de integração](./integration-tests/README.md) descreve os recursos HTTP, a configuração da aplicação de teste e os cenários de validação.
- Os relatórios EGM de [23/11](./2026-11-23_DRIFT_REPORT.md), [29/11](./2026-11-29_DRIFT_REPORT.md) e [30/11](./2026-11-30_DRIFT_REPORT.md) registram a revisão histórica da base `821d188`.

Vai atualizar da v0.18.0? O [guia de migração para a 1.0.0](docs/modules/ROOT/pages/migration-1.0.0.adoc) detalha o contrato público e como reutilizar e validar o volume FILE com a mesma chave e o mesmo Peer ID.

## Início rápido

Use Java 21 ou superior e uma aplicação Maven com o BOM do Quarkus 4.0.0. Escolha uma versão publicada. [Quarkus IPFS no Maven Central](https://central.sonatype.com/artifact/io.github.pedropietro/quarkus-ipfs)

Adicione esta dependência à seção `<dependencies>` do `pom.xml` da aplicação.

```xml
<dependency>
    <groupId>io.github.pedropietro</groupId>
    <artifactId>quarkus-ipfs</artifactId>
    <version>1.0.0</version>
</dependency>
```

O exemplo usa `io.quarkus:quarkus-rest`. Adicione essa dependência se a aplicação ainda não usa Quarkus REST. O POM da extensão declara o JitPack para as dependências do libp2p. Se a política do seu projeto ignorar os repositórios declarados por dependências, adicione este repositório à seção `<repositories>` do POM da aplicação. Crie a seção se necessário.

```xml
<repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
</repository>
```

Crie `src/main/java/org/acme/BlocksResource.java`.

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

No diretório da aplicação, execute `mvn quarkus:dev`. Envie um bloco e recupere-o pelo CID.

```sh
cid=$(curl -fsS -H 'Content-Type: application/octet-stream' \
  --data-binary 'hello ipfs' http://localhost:8080/blocks)
curl -fsS "http://localhost:8080/blocks/$cid"
```

A resposta é `hello ipfs`. O armazenamento padrão `RAM` dura enquanto a aplicação estiver em execução. As chamadas de bloco, DAG, IPNS e Kubo usam um executor gerenciado que não transporta a transação JTA do chamador, então aguardá-las dentro de `@Transactional` não move essa transação para uma thread de trabalho. O trabalho IPFS em si não faz parte da transação. Para persistir blocos, configure `quarkus.ipfs.storage-type=FILE` e indique em `quarkus.ipfs.storage-path` um diretório dedicado em que a aplicação tenha permissão de escrita. [Configuração de armazenamento, Dev Services e rede](docs/modules/ROOT/pages/index.adoc)

## Instalação a partir do código-fonte

Use o Maven Wrapper para instalar uma compilação local.

```sh
git clone https://github.com/pedropietro/quarkus-ipfs.git
cd quarkus-ipfs
./mvnw -B -pl deployment -am install -DskipTests
```

No Windows, substitua `./mvnw` por `.\mvnw.cmd`. O build baixa e verifica o arquivo de fontes da revisão fixada do Nabu.

## Validação da extensão

O Maven Wrapper usa o Maven 3.10.2. A suíte JVM inclui testes com o JAR empacotado.

```sh
./mvnw -B clean verify
```

Em um ambiente Linux com Docker, use Mandrel 25 para compilar e testar o executável nativo para Linux.

```sh
bash ./mvnw -B -pl deployment,integration-tests -am clean verify \
  -Dnative -Dquarkus.native.container-build=true -Dnative.surefire.skip=true \
  -Dquarkus.native.builder-image=quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25
```

O GitHub Actions publica os relatórios Surefire e Failsafe dos jobs JVM e nativo. [Workflow de build](.github/workflows/build.yml)

### Teste de streaming UnixFS com heap limitado

O workflow de build importa e lê um arquivo UnixFS de 512 MiB com heap de 64 MiB e confere o tamanho e o SHA-256 do resultado. A aplicação de testes empacotada usa armazenamento de blocos `FILE` no perfil de produção.

```sh
bash integration-tests/src/test/scripts/unixfs-stream.sh jvm integration-tests/target/quarkus-app
bash integration-tests/src/test/scripts/unixfs-stream.sh native integration-tests/target/*-runner
```

### Teste de interoperabilidade com Kubo

O workflow de build executa os cenários UnixFS, IPNS e HTTP autenticado com o JAR e o executável nativo. Cada cenário usa a imagem do Kubo v0.43.1 fixada por digest, em uma rede interna do Docker própria. O workflow publica um log por cenário e inclui os logs dos contêineres em caso de falha.

Para rodar a mesma suíte localmente, execute o comando do modo que você compilou.

```sh
bash integration-tests/src/test/scripts/kubo-ci.sh jvm integration-tests/target/quarkus-app target/kubo-jvm-logs
bash integration-tests/src/test/scripts/kubo-ci.sh native integration-tests/target/*-runner target/kubo-native-logs
```

### Leitura de arquivo UnixFS em streaming pelo Kubo

Com o bean CDI opcional `KuboClient` habilitado, use `writeFile(cid, output)` para ler um arquivo UnixFS em streaming. A aplicação gerencia o `OutputStream` e aguarda o futuro antes de fechá-lo. O futuro retorna o número de bytes gravados. Prazo excedido, cancelamento ou erro de E/S podem deixar uma saída parcial. O cliente libera a resposta HTTP ao atingir o prazo ou ao cancelar a operação. Uma escrita em curso em um destino que ignora interrupções pode terminar após a falha do futuro. O cliente copia o corpo em blocos de 16 KiB. O futuro só conclui com sucesso após o encerramento HTTP válido, a leitura da quantidade anunciada de bytes e a verificação dos trailers.

```java
try (var output = Files.newOutputStream(destination)) {
    long bytesWritten = kubo.writeFile(cid, output).join();
}
```

Para usar os RPCs autenticados do Kubo, dê ao token bearer acesso a `/api/v0/cat` para arquivos e a `/api/v0/block/get` para blocos brutos.

### Importação de arquivo UnixFS pelo Kubo

Chame `KuboClient.addFile(input, pin)` para enviar um arquivo em streaming e obter seu CID raiz. O cliente pede ao Kubo o mesmo leiaute UnixFS do nó embutido: CIDv1, SHA-256, blocos de 256 KiB, folhas brutas, um DAG balanceado e no máximo 174 ligações por nó de arquivo. Para os mesmos bytes, esse CID coincide com `DagService.addFile(InputStream)`. Esse método endereça só os bytes. `addFile(String, InputStream)` está obsoleto e ignora o nome, então chamadas existentes conservam o mesmo CID. Ligue o CID com `makeDirectory` quando o arquivo precisar de um nome. Use `pin` para escolher se o Kubo deve conservar o arquivo durante a coleta de lixo. Feche o fluxo de entrada na aplicação. Dê ao token bearer acesso a `/api/v0/add` para uploads. As duas operações de arquivo sinalizam erro se o Kubo enviar o trailer HTTP `X-Stream-Error`.

```java
try (var input = Files.newInputStream(source)) {
    String cid = kubo.addFile(input, true).join();
}
```

### Teste do cliente HTTP do Kubo

Execute o script após compilar a aplicação em JVM ou nativo. Ele inicia a aplicação empacotada e um servidor Kubo v0.43.1 com autenticação bearer em uma rede isolada do Docker. O teste verifica a leitura de um bloco bruto e compara o tamanho e o SHA-256 de um arquivo UnixFS de 96 MiB lido com heap de 64 MiB. Com o mesmo limite, também importa um arquivo vazio e outro de 96 MiB, verifica o pinning e lê cada CID retornado usando o cliente e o CLI do Kubo.

```sh
bash integration-tests/src/test/scripts/kubo-http.sh jvm integration-tests/target/quarkus-app
bash integration-tests/src/test/scripts/kubo-http.sh native integration-tests/target/*-runner
```

### Teste de IPNS com Kubo

Execute o script com o JAR empacotado ou com o executável nativo para Linux. Ele inicia a aplicação e dois nós Kubo v0.43.1 em uma rede isolada do Docker. O teste verifica publicação e resolução nos dois sentidos, incluindo um registro somente V2 publicado pelo Kubo.

```sh
bash integration-tests/src/test/scripts/kubo-ipns.sh jvm integration-tests/target/quarkus-app
bash integration-tests/src/test/scripts/kubo-ipns.sh native integration-tests/target/quarkus-ipfs-integration-tests-1.0.0-runner
```

### Teste de UnixFS com Kubo

Compile o JAR de testes de integração com o comando JVM acima. Inicie uma nova instância com limite de 64 MiB para o corpo das requisições HTTP.

```sh
QUARKUS_HTTP_LIMITS_MAX_BODY_SIZE=64M \
  java -jar integration-tests/target/quarkus-app/quarkus-run.jar
```

Em outro terminal, inicie o Kubo em modo offline e execute a troca de blocos a partir da raiz do repositório.

```sh
docker run --rm -d --network none --name quarkus-ipfs-kubo --entrypoint sh ipfs/kubo:v0.43.1 -ec '
  ipfs init --profile=test
  exec ipfs daemon --offline
'
# Aguarde "Daemon is ready" no log do contêiner antes de iniciar o teste.
QUARKUS_URL=http://127.0.0.1:8080 KUBO_CONTAINER=quarkus-ipfs-kubo \
  bash integration-tests/src/test/scripts/kubo-unixfs.sh
docker stop quarkus-ipfs-kubo
```

O teste transfere blocos por CID e verifica se as duas implementações leem o arquivo original de vários blocos e sua entrada de diretório. Também confere se um arquivo maior que 256 KiB e um arquivo que exige ligações aninhadas recebem o mesmo CID raiz do nó embutido e do Kubo.

[Preparação da publicação no Maven Central](docs/publishing-central.md)
