# Relatório de divergências EGM — 23/11/2026

> Registro histórico da revisão 821d188. Os links de código apontam para essa revisão. Os caminhos e números de linha dos READMEs identificam trechos do patch original 8390666.

## README.md

- O README atribui o descarte dos dados em memória ao encerramento do nó. Os recorders chamam `stop()` no desligamento e criam novas instâncias dos armazenamentos a cada inicialização. O momento do descarte depende do ciclo de vida desses objetos. [IpfsRecorder.java](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L63-L64) · [Parada normal](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L88-L94) · [Parada em Dev Services](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L56-L61)

## deployment/README.md

Nenhuma divergência detectada.

## integration-tests/README.md

- O resumo da configuração da aplicação omite `quarkus.ipfs.run-bitswap=false`. A propriedade está declarada no módulo, mas o caminho de inicialização normal usado por ele deixa `runBitswap()` sem consumidor. O valor no arquivo, por si só, não garante um cenário de testes com Bitswap desativado. [Propriedades da aplicação](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/integration-tests/src/main/resources/application.properties#L1-L5) · [Configuração aplicada pelo recorder](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L66-L86)

## runtime/README.md

Nenhuma divergência detectada.

## deployment/src/README.md

Nenhuma divergência detectada.

## integration-tests/src/README.md

Nenhuma divergência detectada.

## runtime/src/README.md

Nenhuma divergência detectada.

## deployment/src/main/README.md

Nenhuma divergência detectada.

## integration-tests/src/main/README.md

Nenhuma divergência detectada.

## runtime/src/main/README.md

Nenhuma divergência detectada.

## deployment/src/main/java/README.md

Nenhuma divergência detectada.

## integration-tests/src/main/java/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/README.md

Nenhuma divergência detectada.

## deployment/src/main/java/io/README.md

Nenhuma divergência detectada.

## integration-tests/src/main/java/io/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/io/README.md

Nenhuma divergência detectada.

## deployment/src/main/java/io/quarkiverse/README.md

Nenhuma divergência detectada.

## integration-tests/src/main/java/io/quarkiverse/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/io/quarkiverse/README.md

Nenhuma divergência detectada.

## deployment/src/main/java/io/quarkiverse/ipfs/README.md

Nenhuma divergência detectada.

## integration-tests/src/main/java/io/quarkiverse/ipfs/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/io/quarkiverse/ipfs/README.md

Nenhuma divergência detectada.

## deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md

- Falta descrever a consequência de `quarkus.ipfs.enabled=false` para a injeção CDI. `additionalBeans()` mantém `IpfsClient`, que exige `EmbeddedIpfs`, enquanto `produceIpfsBeans()` deixa de produzir esse bean. A disponibilidade da dependência passa a depender de outro produtor. [Registro de beans](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L45-L55) · [Produção do nó](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L62-L70) · [Injeção do cliente](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsClient.java#L15-L16)

## integration-tests/src/main/java/io/quarkiverse/ipfs/it/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md

- O contrato de `BlockService` descreve o future excepcional para bloco ausente e omite a decodificação síncrona de CID. Uma exceção de `Cid.decode()` sai da própria chamada a `get()`, `has()`, `remove()` ou `getLocal()`, antes da devolução de um future. [BlockService.get()](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/BlockService.java#L29-L38) · [Operações locais](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/BlockService.java#L52-L75)
- A interface de `DagService.addFile()` omite o parâmetro `name`. O método recebe o nome e calcula o CID a partir dos bytes e dos links gerados. O nome fica fora do conteúdo gravado. [DagService.addFile()](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L35-L55)
- O contrato de `DagService.makeDirectory()` omite o papel da ordem das entradas. O nó é serializado na ordem de iteração de `entries.entrySet()`. Quando a ordem muda, os bytes serializados e o CID podem mudar. [Gravação do nó](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L95-L100) · [Serialização dos links](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/DagService.java#L150-L161)
- O contrato de `IpnsService.publish()` omite `hoursTtl`. O chamador informa o tempo de validade em horas e o método o encaminha a `publishValue()`. [IpnsService.publish()](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpnsService.java#L33-L42)
- A descrição de `IpfsDevServiceNode` omite sua relação com o ciclo de vida. A referência estática fica sem consumidores nas fontes Java de produção. O registro CDI do nó de Dev Services usa os valores de `IpfsDevServicesBuildItem`. [Referência estática](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServiceNode.java#L11-L30) · [Seleção do nó](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java#L75-L85)

## deployment/src/main/java/io/quarkiverse/ipfs/deployment/devservices/README.md

- O contrato de desligamento omite a ordem de execução. Dev Services registra a parada por `addLastShutdownTask()`. O fluxo normal usa `addShutdownTask()`. [Recorder de Dev Services](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L56-L61) · [Recorder normal](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L88-L94)

## runtime/src/main/java/io/quarkiverse/ipfs/runtime/config/README.md

- O contrato deixa implícito o alcance das propriedades de runtime. `swarm-addresses`, `bootstrap-addresses`, `identity-private-key`, `provide-blocks` e `async-bootstrap` alimentam o fluxo normal. Dev Services gera a própria identidade, monta o endereço TCP de loopback a partir de sua porta, passa uma lista de bootstrap vazia e chama `start(false)` com o anúncio de blocos desativado. [Opções do fluxo normal](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L66-L86) · [Identidade no fluxo normal](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsRecorder.java#L102-L107) · [Opções de Dev Services](https://github.com/pedropietro/quarkus-ipfs/blob/821d18807494c96fba0bbee3aebe1dc162ccd96f/runtime/src/main/java/io/quarkiverse/ipfs/runtime/IpfsDevServicesRecorder.java#L33-L54)

## runtime/src/main/java/io/quarkiverse/ipfs/runtime/graal/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/io/quarkiverse/ipfs/runtime/health/README.md

Nenhuma divergência detectada.
