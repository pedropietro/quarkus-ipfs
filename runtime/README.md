# Quarkus Nabu Runtime

## Visão geral

O artefato `quarkus-nabu` reúne o nó IPFS embutido com Nabu e o cliente HTTP para um nó Kubo externo. O módulo `deployment` registra os beans conforme a configuração da aplicação. [POM do módulo](./pom.xml) · [Deployment](../deployment/README.md)

## Subdiretórios e limites

- [Fontes de runtime](./src/README.md) reúne a árvore Java e os metadados da extensão.
- [Serviços e ciclo de vida](./src/main/java/io/quarkiverse/ipfs/runtime/README.md) documenta blocos, UnixFS, IPNS, swarm, o recorder e o cliente Kubo.
- [Configuração](./src/main/java/io/quarkiverse/ipfs/runtime/config/README.md), [prontidão](./src/main/java/io/quarkiverse/ipfs/runtime/health/README.md) e [compatibilidade nativa](./src/main/java/io/quarkiverse/ipfs/runtime/graal/README.md) detalham as integrações do módulo.

## Interface

- `IpfsClient.getNode()` expõe o `EmbeddedIpfs`. Os beans `BlockService`, `DagService`, `IpnsService` e `SwarmService` operam sobre esse nó.
- `IpfsRecorder.start()` inicializa o nó e `nodeInfo()` extrai sua identidade. `KuboClient` oferece operações de bloco e arquivo via RPC.

## Invariantes

- Com `quarkus.ipfs.enabled=true`, o deployment registra `EmbeddedIpfs`, `IpfsNodeInfo` e `IpfsMetrics` em `RUNTIME_INIT`. A configuração `quarkus.ipfs.kubo.enabled=true` habilita o cliente externo separadamente. [Registro do nó](../deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java) · [Registro do cliente](../deployment/src/main/java/io/quarkiverse/ipfs/deployment/KuboProcessor.java)
- O recorder usa armazenamento em memória por padrão. Com `storage-type=FILE`, persiste os blocos no diretório configurado e mantém os registros DHT em memória. [Ciclo de vida do nó](./src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java)

## Efeitos colaterais

- O recorder abre os endereços de escuta, registra o encerramento no `ShutdownContext` e cria a pasta de blocos quando a persistência em disco está habilitada. [IpfsRecorder](./src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java)

## Verificação

Use os comandos da [validação da extensão](../README.pt-BR.md#validação-da-extensão).
