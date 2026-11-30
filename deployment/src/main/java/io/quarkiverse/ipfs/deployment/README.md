# `io.quarkiverse.ipfs.deployment`

## Visão geral

Este pacote conecta a API CDI, o ciclo de vida do nó Nabu, o cliente Kubo e a configuração de imagem nativa ao build do Quarkus.

## Interface

- `IpfsProcessor.feature()` declara a feature `ipfs`. `additionalBeans()` registra `IpfsClient`, `BlockService`, `DagService`, `IpnsService` e `SwarmService` com escopo padrão de aplicação. `produceIpfsBeans()` usa os recorders para registrar `EmbeddedIpfs`, `IpfsNodeInfo` e `IpfsMetrics` em `RUNTIME_INIT`. [IpfsProcessor](./IpfsProcessor.java)
- `KuboProcessor` registra `KuboClient` e `KuboMetrics` e contribui com suporte SSL para imagem nativa quando o cliente Kubo está habilitado. [KuboProcessor](./KuboProcessor.java)
- `IpfsHealthProcessor` fornece itens de build para a prontidão local do IPFS e para a prontidão do Kubo externo. `IpfsNativeProcessor` fornece metadados de reflexão, inicialização em runtime e recursos de imagem nativa. [Prontidão](./IpfsHealthProcessor.java) · [Imagem nativa](./IpfsNativeProcessor.java)

## Invariantes

- `quarkus.ipfs.enabled=false` interrompe o registro dos serviços e a inicialização do nó embutido. A habilitação do cliente externo segue `quarkus.ipfs.kubo.enabled`. [IpfsProcessor](./IpfsProcessor.java) · [KuboProcessor](./KuboProcessor.java)
- Em modo de desenvolvimento ou teste, com Dev Services habilitados no Quarkus e na extensão, o processador passa `quarkus.ipfs.devservices.port` ao recorder como porta padrão. Nos demais casos, passa `0`. Quando há endereços configurados em `quarkus.ipfs.swarm-addresses`, o recorder usa esses endereços. [Seleção da porta](./IpfsProcessor.java) · [Inicialização do nó](../../../../../../../../runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java)
- O check local exige `quarkus.ipfs.enabled`, `quarkus.ipfs.health-enabled` e a capacidade SmallRye Health. O check externo exige `quarkus.ipfs.kubo.enabled`, `quarkus.ipfs.kubo.health-enabled` e a mesma capacidade. A exportação de métricas exige `quarkus.ipfs.metrics-enabled` e a capacidade Micrometer. [Prontidão](./IpfsHealthProcessor.java) · [Métricas do nó](./IpfsProcessor.java) · [Métricas do Kubo](./KuboProcessor.java)

## Efeitos colaterais

- `IpfsProcessor.produceIpfsBeans()` agenda `IpfsRecorder.start()`, que abre o nó e registra seu encerramento. `IpfsRecorder.nodeInfo()` extrai a chave privada e o `PeerId` do host inicializado. [Recorder](../../../../../../../../runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java)
- Em builds nativos ou de fontes nativas, `skipUnavailableDnsProviders()` substitui a instanciação do provedor Android no construtor de `ResolverConfig`. Também substitui a do Windows quando as classes de JNA exigidas estão ausentes. [Transformação de bytecode](./IpfsNativeProcessor.java)

## Verificação

Use os comandos da [validação da extensão](../../../../../../../../README.pt-BR.md#validação-da-extensão).
