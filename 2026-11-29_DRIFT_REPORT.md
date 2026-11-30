# Relatório de divergências EGM — 29/11/2026

> Registro histórico da revisão 821d188. Os links de código apontam para essa revisão. Os caminhos e números de linha dos READMEs identificam trechos do patch original 8390666.

A revisão estática comparou os seis READMEs atualizados com as fontes e os manifests atuais. Os **10 achados originais foram resolvidos na documentação**. A revisão identificou **3 pendências adicionais** em dois READMEs. [Relatório anterior](./2026-11-23_DRIFT_REPORT.md)

## README.md

Nenhuma divergência detectada.

## integration-tests/README.md

Nenhuma divergência detectada.

## deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md

- A descrição dos efeitos colaterais apresenta a ausência de um nó de Dev Services como condição suficiente para iniciar o nó normal. Em `produceIpfsBeans()`, `quarkus.ipfs.enabled=false` encerra o processamento antes da escolha do caminho de inicialização. O recorder normal só é chamado com a extensão habilitada e sem um nó de Dev Services. `deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md:22` · [Guarda e seleção do recorder](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L68-L85)

## runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md

- O contrato de `DagService.getFile()` descreve a concatenação dos blocos ligados e omite o retorno direto. Um CID com codec `Raw` devolve os bytes do próprio bloco. Para os demais codecs, se o parser devolver uma lista vazia de links, o método devolve os bytes do bloco raiz. `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:30` · [DagService.getFile()](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L64-L81)
- O contrato de `SwarmService.connect()` e `disconnect()` informa os formatos dos argumentos e omite quando eventuais erros de interpretação chegam ao chamador. A criação de `Multiaddr` e a decodificação de `PeerId` ocorrem antes de o método devolver o `CompletableFuture`. Exceções nessa etapa são síncronas. `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:15` · [SwarmService.connect() e disconnect()](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/SwarmService.java#L30-L44)

## deployment/src/main/java/io/quarkiverse/ipfs/deployment/devservices/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/io/quarkiverse/ipfs/runtime/config/README.md

Nenhuma divergência detectada.

## Conferência dos achados originais

| Nº | Achado | Situação | Evidência |
| --- | --- | --- | --- |
| 1 | Armazenamento em memória e desligamento | Resolvido | Os dois fluxos criam novos armazenamentos a cada inicialização e aguardam a parada com `stop().get()` no desligamento. `README.md:26-31` · [Recorder normal](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L63-L90) · [Recorder de Dev Services](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L44-L58) |
| 2 | `run-bitswap=false` na integração | Resolvido | O módulo declara a propriedade. A construção normal do nó ocorre sem consultar `runBitswap()`. `integration-tests/README.md:22` · [Propriedades do módulo](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/integration-tests/src/main/resources/application.properties#L3) · [Construção do nó](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L66-L86) |
| 3 | Injeção CDI com `enabled=false` | Resolvido | `IpfsClient` permanece registrado e sua injeção de `EmbeddedIpfs` depende de outro bean desse tipo quando o processador retorna sem produzir o nó. `deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md:16` · [Registro do cliente](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L45-L48) · [Guarda da produção do nó](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L68-L70) · [Injeção no cliente](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsClient.java#L15-L16) |
| 4 | Decodificação de CID em `BlockService` | Resolvido | `get()`, `has()`, `remove()` e `getLocal()` decodificam o CID na própria chamada. Uma exceção nessa etapa ocorre antes da devolução do future. `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:29` · [Busca](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/BlockService.java#L29-L38) · [Operações locais](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/BlockService.java#L52-L75) |
| 5 | Parâmetro `name` em `addFile()` | Resolvido | A assinatura inclui `name`. O método usa os bytes de `data` e os links dos blocos para persistir o conteúdo e obter o CID. `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:13` · [DagService.addFile()](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L35-L55) |
| 6 | Ordem das entradas em `makeDirectory()` | Resolvido | Os links são serializados na ordem de iteração de `entries.entrySet()`, que pode alterar o CID final. `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:31` · [Gravação do diretório](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L95-L100) · [Serialização dos links](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L150-L161) |
| 7 | Validade dos registros IPNS | Resolvido | `publish()` repassa `hoursTtl` a `publishValue()` como tempo de validade em horas. `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:32` · [IpnsService.publish()](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpnsService.java#L33-L42) |
| 8 | Referência estática de `IpfsDevServiceNode` | Resolvido | A classe está sem consumidores nas fontes Java de produção. A seleção do nó e da identidade usa os valores de `IpfsDevServicesBuildItem`. `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:27` · [Referência estática](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServiceNode.java#L11-L32) · [Seleção do nó](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L75-L85) |
| 9 | Ordem do desligamento em Dev Services | Resolvido | Dev Services registra a parada em `addLastShutdownTask()`. A inicialização normal registra a parada em `addShutdownTask()`. `deployment/src/main/java/io/quarkiverse/ipfs/deployment/devservices/README.md:20` · [Parada em Dev Services](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L56-L61) · [Parada normal](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L88-L94) |
| 10 | Opções de inicialização aplicadas ao nó | Resolvido | O fluxo normal lê `swarm-addresses`, `bootstrap-addresses`, `identity-private-key`, `provide-blocks` e `async-bootstrap`. Dev Services gera sua identidade, usa a porta configurada no loopback, passa uma lista de bootstrap vazia, desativa o anúncio de blocos e chama `start(false)`. `runtime/src/main/java/io/quarkiverse/ipfs/runtime/config/README.md:17-18` · [Opções normais](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L66-L86) · [Identidade normal](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L102-L107) · [Opções de Dev Services](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L33-L54) |

## Revalidação das três pendências

A revisão estática dos dois READMEs corrigidos confirmou os três achados como resolvidos. Nenhuma divergência permaneceu nos trechos reavaliados.

| Achado | Situação | Evidência |
| --- | --- | --- |
| Condição para iniciar o nó pelo fluxo normal | Resolvido | O README exige `quarkus.ipfs.enabled=true` e a ausência de um nó fornecido por Dev Services. O processador avalia essas condições antes de chamar o recorder normal. `deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md:22` · [IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L68-L85) |
| Retorno direto em `DagService.getFile()` | Resolvido | O README descreve os três caminhos. O método devolve os bytes do bloco `Raw`, devolve os bytes da raiz quando a leitura dos links retorna uma lista vazia ou concatena os blocos referenciados na ordem dos links. `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:30` · [DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L64-L85) |
| Exceções síncronas em `SwarmService` | Resolvido | O README informa que erros ao interpretar o multiendereço de `connect()` ou decodificar o `PeerId` de `disconnect()` chegam ao chamador antes de o método devolver o `CompletableFuture`. `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:15` · [SwarmService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/SwarmService.java#L30-L50) |

## Revisão final dos 29 READMEs

A revisão estática comparou os 29 READMEs com as fontes Java e a configuração de build e execução. Os **13 achados anteriores continuam resolvidos** nos trechos em que foram corrigidos. A revisão identificou **3 novas lacunas documentais em 3 READMEs**.

### README.md

Nenhuma divergência detectada.

### deployment/README.md

Nenhuma divergência detectada.

### deployment/src/main/java/io/quarkiverse/ipfs/deployment/devservices/README.md

Nenhuma divergência detectada.

### deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md

Nenhuma divergência detectada.

### deployment/src/main/java/io/quarkiverse/ipfs/README.md

Nenhuma divergência detectada.

### deployment/src/main/java/io/quarkiverse/README.md

Nenhuma divergência detectada.

### deployment/src/main/java/io/README.md

Nenhuma divergência detectada.

### deployment/src/main/java/README.md

Nenhuma divergência detectada.

### deployment/src/main/README.md

Nenhuma divergência detectada.

### deployment/src/README.md

Nenhuma divergência detectada.

### integration-tests/README.md

Nenhuma divergência detectada.

### integration-tests/src/main/java/io/quarkiverse/ipfs/it/README.md

- O contrato de `GET /ipfs/block/{cid}` cobre a resposta de sucesso e omite o caso em que a busca não encontra o bloco. `BlockService.get()` devolve um future com `IllegalStateException`. A chamada a `.get()` no recurso propaga `ExecutionException`, com a falha do serviço como causa. O recurso deixa a conversão da exceção em resposta HTTP a cargo do Quarkus. `integration-tests/src/main/java/io/quarkiverse/ipfs/it/README.md:14` · [Busca sem resultados](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/BlockService.java#L29-L39) · [Recurso HTTP](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/integration-tests/src/main/java/io/quarkiverse/ipfs/it/IpfsResource.java#L67-L72)

### integration-tests/src/main/java/io/quarkiverse/ipfs/README.md

Nenhuma divergência detectada.

### integration-tests/src/main/java/io/quarkiverse/README.md

Nenhuma divergência detectada.

### integration-tests/src/main/java/io/README.md

Nenhuma divergência detectada.

### integration-tests/src/main/java/README.md

Nenhuma divergência detectada.

### integration-tests/src/main/README.md

Nenhuma divergência detectada.

### integration-tests/src/README.md

Nenhuma divergência detectada.

### runtime/README.md

- O resumo afirma que o processador produz os beans sintéticos `EmbeddedIpfs` e `IpfsNodeInfo` em `RUNTIME_INIT` e omite a condição de habilitação. Com `quarkus.ipfs.enabled=false`, `produceIpfsBeans()` retorna antes de registrar os beans. `runtime/README.md:20` · [Guarda do processador](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L68-L70) · [Registro dos beans](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L88-L102)

### runtime/src/main/java/io/quarkiverse/ipfs/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/io/quarkiverse/ipfs/runtime/config/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/io/quarkiverse/ipfs/runtime/graal/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/io/quarkiverse/ipfs/runtime/health/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md

- O contrato de `DagService.addFile()` descreve a gravação dos blocos e omite a possibilidade de gravação parcial. Para arquivos grandes, o método grava cada bloco antes de gravar a raiz. Se uma gravação posterior falhar, os blocos já gravados podem permanecer no armazenamento. `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:38` · [Gravação dos blocos e da raiz](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L44-L56)

### runtime/src/main/java/io/quarkiverse/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/io/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/README.md

Nenhuma divergência detectada.

### runtime/src/main/README.md

Nenhuma divergência detectada.

### runtime/src/README.md

Nenhuma divergência detectada.

### Rechecagem dos 13 achados anteriores

| Nº | Achado | Situação | Referências |
| --- | --- | --- | --- |
| 1 | Armazenamento em memória e desligamento | Resolvido | `README.md:26-31` · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L63-L94) · [IpfsDevServicesRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L44-L61) |
| 2 | `run-bitswap=false` na integração | Resolvido | `integration-tests/README.md:22` · [application.properties](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/integration-tests/src/main/resources/application.properties#L3) · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L66-L86) |
| 3 | Injeção CDI com `enabled=false` | Resolvido | `deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md:16` · [IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L45-L47) · [IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L68-L70) · [IpfsClient.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsClient.java#L15-L16) |
| 4 | Decodificação síncrona de CID | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:29` · [BlockService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/BlockService.java#L29-L39) · [BlockService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/BlockService.java#L52-L75) |
| 5 | Parâmetro `name` em `DagService.addFile()` | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:13` · [DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L35-L57) |
| 6 | Ordem das entradas e CID do diretório | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:31` · [DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L95-L100) · [DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L150-L161) |
| 7 | Validade em horas dos registros IPNS | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:32` · [IpnsService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpnsService.java#L33-L42) |
| 8 | Referência estática e valores de Dev Services | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:27` · [IpfsDevServiceNode.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServiceNode.java#L11-L32) · [IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L75-L85) |
| 9 | Ordem do desligamento em Dev Services | Resolvido | `deployment/src/main/java/io/quarkiverse/ipfs/deployment/devservices/README.md:20` · [IpfsDevServicesRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L56-L61) · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L88-L94) |
| 10 | Opções aplicadas em cada fluxo de inicialização | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/config/README.md:17-18` · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L66-L86) · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L102-L107) · [IpfsDevServicesRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L33-L54) |
| 11 | Condições para o fluxo normal | Resolvido | `deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md:22` · [IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L68-L85) |
| 12 | Retorno direto em `DagService.getFile()` | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:30` · [DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L64-L85) |
| 13 | Exceções síncronas em `SwarmService` | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:15` · [SwarmService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/SwarmService.java#L30-L50) |

## Revalidação dos 16 achados

A revisão estática comparou as descrições atualizadas com o código-fonte e a configuração. Os **16 achados foram confirmados como resolvidos na documentação**, incluindo as três lacunas identificadas na revisão dos 29 READMEs.

| Nº | Achado | Situação | Referências |
| --- | --- | --- | --- |
| 1 | Armazenamento em memória e desligamento | Resolvido | `README.md:26-31` · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L63-L94) · [IpfsDevServicesRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L44-L61) |
| 2 | `run-bitswap=false` na integração | Resolvido | `integration-tests/README.md:22` · [application.properties](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/integration-tests/src/main/resources/application.properties#L3) · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L66-L86) |
| 3 | Injeção CDI com `enabled=false` | Resolvido | `deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md:16` · [IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L45-L47) · [IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L68-L70) · [IpfsClient.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsClient.java#L15-L16) |
| 4 | Decodificação síncrona de CID | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:29` · [BlockService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/BlockService.java#L29-L39) · [BlockService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/BlockService.java#L52-L75) |
| 5 | Parâmetro `name` em `DagService.addFile()` | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:13` · [DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L35-L57) |
| 6 | Ordem das entradas e CID do diretório | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:31` · [DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L95-L100) · [DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L150-L161) |
| 7 | Validade em horas dos registros IPNS | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:32` · [IpnsService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpnsService.java#L33-L42) |
| 8 | Referência estática e valores de Dev Services | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:27` · [IpfsDevServiceNode.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServiceNode.java#L11-L32) · [IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L75-L85) |
| 9 | Ordem do desligamento em Dev Services | Resolvido | `deployment/src/main/java/io/quarkiverse/ipfs/deployment/devservices/README.md:20` · [IpfsDevServicesRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L56-L61) · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L88-L94) |
| 10 | Opções aplicadas em cada fluxo de inicialização | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/config/README.md:17-18` · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L66-L86) · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L102-L107) · [IpfsDevServicesRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L33-L54) |
| 11 | Condições para o fluxo normal | Resolvido | `deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md:22` · [IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L68-L85) |
| 12 | Retorno direto em `DagService.getFile()` | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:30` · [DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L64-L85) |
| 13 | Exceções síncronas em `SwarmService` | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:15` · [SwarmService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/SwarmService.java#L30-L50) |
| 14 | Registro dos beans sintéticos condicionado à habilitação | Resolvido | `runtime/README.md:20` · [Guarda e registro em IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L62-L102) |
| 15 | Possibilidade de gravação parcial em `DagService.addFile()` | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:38` · [Gravação dos blocos e da raiz em DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L35-L57) |
| 16 | Propagação da falha na busca HTTP de bloco | Resolvido | `integration-tests/src/main/java/io/quarkiverse/ipfs/it/README.md:14` · [Future excepcional em BlockService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/BlockService.java#L29-L39) · [Chamada a `.get()` em IpfsResource.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/integration-tests/src/main/java/io/quarkiverse/ipfs/it/IpfsResource.java#L67-L72) |

## Revisão final dos 29 READMEs após as últimas correções

A revisão estática conferiu os 29 READMEs contra as fontes Java e a configuração atual. Os **16 achados anteriores continuam resolvidos**. A revisão identificou **uma imprecisão adicional** no README da integração, sobre a escolha do armazenamento. [Referências dos 16 achados](#revalidação-dos-16-achados)

### README.md

Nenhuma divergência detectada.

### deployment/README.md

Nenhuma divergência detectada.

### deployment/src/main/java/io/quarkiverse/ipfs/deployment/devservices/README.md

Nenhuma divergência detectada.

### deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md

Nenhuma divergência detectada.

### deployment/src/main/java/io/quarkiverse/ipfs/README.md

Nenhuma divergência detectada.

### deployment/src/main/java/io/quarkiverse/README.md

Nenhuma divergência detectada.

### deployment/src/main/java/io/README.md

Nenhuma divergência detectada.

### deployment/src/main/java/README.md

Nenhuma divergência detectada.

### deployment/src/main/README.md

Nenhuma divergência detectada.

### deployment/src/README.md

Nenhuma divergência detectada.

### integration-tests/README.md

- A expressão “seleciona armazenamento `RAM`” atribui a escolha do armazenamento à propriedade `quarkus.ipfs.storage-type`. O arquivo de integração declara `RAM`. O recorder normal instancia `RamBlockstore` e `RamRecordStore` diretamente e usa essas instâncias para iniciar o nó, independentemente dessa propriedade. `integration-tests/README.md:21` · [Valor declarado](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/integration-tests/src/main/resources/application.properties#L1) · [Construção do nó](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L49-L86) · `runtime/src/main/java/io/quarkiverse/ipfs/runtime/config/README.md:19`

### integration-tests/src/main/java/io/quarkiverse/ipfs/it/README.md

Nenhuma divergência detectada.

### integration-tests/src/main/java/io/quarkiverse/ipfs/README.md

Nenhuma divergência detectada.

### integration-tests/src/main/java/io/quarkiverse/README.md

Nenhuma divergência detectada.

### integration-tests/src/main/java/io/README.md

Nenhuma divergência detectada.

### integration-tests/src/main/java/README.md

Nenhuma divergência detectada.

### integration-tests/src/main/README.md

Nenhuma divergência detectada.

### integration-tests/src/README.md

Nenhuma divergência detectada.

### runtime/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/io/quarkiverse/ipfs/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/io/quarkiverse/ipfs/runtime/config/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/io/quarkiverse/ipfs/runtime/graal/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/io/quarkiverse/ipfs/runtime/health/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/io/quarkiverse/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/io/README.md

Nenhuma divergência detectada.

### runtime/src/main/java/README.md

Nenhuma divergência detectada.

### runtime/src/main/README.md

Nenhuma divergência detectada.

### runtime/src/README.md

Nenhuma divergência detectada.

## Revalidação dos 17 achados

A comparação dos READMEs com o código-fonte e a configuração confirmou os **17 achados como resolvidos na documentação**. O README de integração agora registra o valor declarado de `storage-type` e explica que o recorder normal cria o armazenamento em memória independentemente desse valor.

| Nº | Achado | Situação | Referências |
| --- | --- | --- | --- |
| 1 | Armazenamento em memória e desligamento | Resolvido | `README.md:26-31` · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L63-L94) · [IpfsDevServicesRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L44-L61) |
| 2 | `run-bitswap=false` na integração | Resolvido | `integration-tests/README.md:22` · [application.properties](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/integration-tests/src/main/resources/application.properties#L3) · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L66-L86) |
| 3 | Injeção CDI com `enabled=false` | Resolvido | `deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md:16` · [IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L45-L47) · [IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L68-L70) · [IpfsClient.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsClient.java#L15-L16) |
| 4 | Decodificação síncrona de CID | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:29` · [BlockService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/BlockService.java#L29-L39) · [BlockService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/BlockService.java#L52-L75) |
| 5 | Parâmetro `name` em `DagService.addFile()` | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:13` · [DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L35-L57) |
| 6 | Ordem das entradas e CID do diretório | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:31` · [DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L95-L100) · [DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L150-L161) |
| 7 | Validade em horas dos registros IPNS | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:32` · [IpnsService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpnsService.java#L33-L42) |
| 8 | Referência estática e valores de Dev Services | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:27` · [IpfsDevServiceNode.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServiceNode.java#L11-L32) · [IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L75-L85) |
| 9 | Ordem do desligamento em Dev Services | Resolvido | `deployment/src/main/java/io/quarkiverse/ipfs/deployment/devservices/README.md:20` · [IpfsDevServicesRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L56-L61) · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L88-L94) |
| 10 | Opções aplicadas em cada fluxo de inicialização | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/config/README.md:17-18` · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L66-L86) · [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L102-L107) · [IpfsDevServicesRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L33-L54) |
| 11 | Condições para o fluxo normal | Resolvido | `deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md:22` · [IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L68-L85) |
| 12 | Retorno direto em `DagService.getFile()` | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:30` · [DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L64-L85) |
| 13 | Exceções síncronas em `SwarmService` | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:15` · [SwarmService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/SwarmService.java#L30-L50) |
| 14 | Registro dos beans sintéticos condicionado à habilitação | Resolvido | `runtime/README.md:20` · [Guarda e registro em IpfsProcessor.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L62-L102) |
| 15 | Possibilidade de gravação parcial em `DagService.addFile()` | Resolvido | `runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md:38` · [Gravação dos blocos e da raiz em DagService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L35-L57) |
| 16 | Propagação da falha na busca HTTP de bloco | Resolvido | `integration-tests/src/main/java/io/quarkiverse/ipfs/it/README.md:14` · [Future excepcional em BlockService.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/BlockService.java#L29-L39) · [Chamada a `.get()` em IpfsResource.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/integration-tests/src/main/java/io/quarkiverse/ipfs/it/IpfsResource.java#L67-L72) |
| 17 | Efeito de `storage-type` na integração | Resolvido | `integration-tests/README.md:21` · [Valor declarado](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/integration-tests/src/main/resources/application.properties#L1) · [Construção do nó](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L49-L86) |
