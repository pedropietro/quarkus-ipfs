# Relatório de divergências EGM — 30/11/2026

[Resultado da revisão pós-merge do PR #58](#revisão-pós-merge-do-pr-58)

> As seções históricas registram a revisão `821d188`. Os links de código dessas seções apontam para essa revisão. Os caminhos e números de linha dos READMEs identificam trechos do patch original `8390666`.

A revisão estática comparou os 29 READMEs com as fontes Java, a configuração da extensão e os POMs atuais. **Os 17 achados anteriores continuam resolvidos na documentação. Nenhuma nova divergência foi detectada.** [Relatório anterior](./2026-11-29_DRIFT_REPORT.md#revalidação-dos-17-achados)

## Revalidação dos 17 achados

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

## README.md

Nenhuma divergência detectada.

## deployment/README.md

Nenhuma divergência detectada.

## deployment/src/main/java/io/quarkiverse/ipfs/deployment/devservices/README.md

Nenhuma divergência detectada.

## deployment/src/main/java/io/quarkiverse/ipfs/deployment/README.md

Nenhuma divergência detectada.

## deployment/src/main/java/io/quarkiverse/ipfs/README.md

Nenhuma divergência detectada.

## deployment/src/main/java/io/quarkiverse/README.md

Nenhuma divergência detectada.

## deployment/src/main/java/io/README.md

Nenhuma divergência detectada.

## deployment/src/main/java/README.md

Nenhuma divergência detectada.

## deployment/src/main/README.md

Nenhuma divergência detectada.

## deployment/src/README.md

Nenhuma divergência detectada.

## integration-tests/README.md

Nenhuma divergência detectada.

## integration-tests/src/main/java/io/quarkiverse/ipfs/it/README.md

Nenhuma divergência detectada.

## integration-tests/src/main/java/io/quarkiverse/ipfs/README.md

Nenhuma divergência detectada.

## integration-tests/src/main/java/io/quarkiverse/README.md

Nenhuma divergência detectada.

## integration-tests/src/main/java/io/README.md

Nenhuma divergência detectada.

## integration-tests/src/main/java/README.md

Nenhuma divergência detectada.

## integration-tests/src/main/README.md

Nenhuma divergência detectada.

## integration-tests/src/README.md

Nenhuma divergência detectada.

## runtime/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/io/quarkiverse/ipfs/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/io/quarkiverse/ipfs/runtime/config/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/io/quarkiverse/ipfs/runtime/graal/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/io/quarkiverse/ipfs/runtime/health/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/io/quarkiverse/ipfs/runtime/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/io/quarkiverse/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/io/README.md

Nenhuma divergência detectada.

## runtime/src/main/java/README.md

Nenhuma divergência detectada.

## runtime/src/main/README.md

Nenhuma divergência detectada.

## runtime/src/README.md

Nenhuma divergência detectada.

## Revisão pós-merge do PR #58

A revisão EGM final comparou os 29 READMEs com as fontes, a configuração Maven, os scripts de integração e os workflows da `main` em `3ee023c`. **As duas lacunas de verificação continuam resolvidas. Nenhuma nova divergência foi detectada.**

### README.md

- **Revalidado.** O exemplo de UnixFS com Kubo inicia o JAR com `QUARKUS_HTTP_LIMITS_MAX_BODY_SIZE=64M`, o mesmo limite usado no cenário automatizado. [Guia em inglês](./README.md#verify-unixfs-with-kubo) · [Script de integração](./integration-tests/src/test/scripts/kubo-unixfs.sh#L30)

### README.pt-BR.md

- **Revalidado.** O comando em português aplica o limite de 64 MiB ao iniciar a aplicação. O cenário envia um arquivo de 43,75 MiB. A sintaxe dos comandos de inicialização dos dois guias passou na verificação com `bash -n`. [Guia em pt-BR](./README.pt-BR.md#teste-de-unixfs-com-kubo)

### runtime/src/main/java/io/quarkiverse/ipfs/runtime/graal/README.md

- **Revalidado.** O comando indicado usa `-Dnative`, que ativa o perfil `native-image` da aplicação de integração. O passo que substitui os provedores DNS está condicionado ao build nativo ou à geração de fontes nativas. [README do pacote](./runtime/src/main/java/io/quarkiverse/ipfs/runtime/graal/README.md#verificação) · [Condição do passo de build](./deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsNativeProcessor.java#L31)

### Validação dos links

A revisão final revalidou os 150 links internos dos READMEs e os 9 dos relatórios, incluindo as âncoras. Na revisão anterior, as dez URLs externas dos READMEs responderam com HTTP 200.
