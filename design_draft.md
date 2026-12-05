# Plano de entrega e migração do Quarkus IPFS 1.0.0

Atualizado em 2 de dezembro de 2026. A tag `v1.0.0` aponta para `58bdee4`, merge do PR de preparação na `main`. O artefato é `io.github.pedropietro:quarkus-ipfs:1.0.0`, com BOM do Quarkus `4.0.0` e Java 21 como mínimo. A CI verifica JVM 21 e 25 e o executável Linux com Mandrel 25. [Commit da tag](https://github.com/pedropietro/quarkus-ipfs/commit/58bdee4173d277b6bec4351429e3da9806d35911) · [POM](https://github.com/pedropietro/quarkus-ipfs/blob/v1.0.0/pom.xml) · [Matriz de build](https://github.com/pedropietro/quarkus-ipfs/blob/v1.0.0/.github/workflows/build.yml)

## Entregas que fundamentam a v1.0.0

| Versão | Entrega |
| --- | --- |
| `0.14.0` | O cliente Kubo fecha a conexão HTTP/1.x quando uma rejeição HTTP 413 antecipada ou um cancelamento interrompe um upload ainda ativo. A fonte continua sob responsabilidade do chamador. O consumidor publicado verifica o fechamento e executa outro upload enquanto a fonte original está pausada. |
| `0.15.0` | O `DagService` lista entradas diretas de diretórios UnixFS HAMT sem buscar os blocos das entradas nomeadas. O cenário de upload pausado ganhou cobertura com Nginx HTTPS e transferência concorrente. |
| `0.16.0` | `findDirectoryEntry` busca o nome exato em diretórios planos e HAMT. A busca e a listagem compartilham `quarkus.ipfs.directory-listing-timeout`, com padrão de 30 segundos. |
| `0.17.0` | `makeHamtDirectory` grava diretórios UnixFS HAMT, inclusive vazios, com CID e tamanho cumulativo do DAG (`Tsize`) para cada entrada. |
| `0.18.0` | `addFileWithSize` e `makeHamtDirectoryWithSize` devolvem `DirectoryLink` com CID e `Tsize`. A suíte verifica que uma falha em um subshard deixa a raiz ausente, que a nova tentativa reproduz o CID e que o diretório reabre em `FILE` com Bitswap desligado. |

[Plano de implementação original](https://github.com/pedropietro/quarkus-ipfs/blob/v1.0.0/docs/designs/quarkus-ipfs.md) · [Histórico no README](https://github.com/pedropietro/quarkus-ipfs/blob/v1.0.0/README.pt-BR.md#0140) · [Verificação do consumidor publicado](https://github.com/pedropietro/quarkus-ipfs/blob/v1.0.0/docs/publishing-central.md#publish-a-tagged-release-manually)

## Contrato público e critérios de aceite

- **API e configuração.** A referência é a v0.18.0 publicada. O contrato cobre a disponibilidade dos beans CDI, as assinaturas que expõem tipos do Nabu e do IPFS e as 21 chaves `quarkus.ipfs.*` da referência. O `KuboClient` tem habilitação independente do nó embutido. Remoções e alterações incompatíveis exigem uma versão principal e um guia de migração. [Contrato público](https://github.com/pedropietro/quarkus-ipfs/blob/v1.0.0/docs/designs/public-contract.md) · [Modelo de referência](https://github.com/pedropietro/quarkus-ipfs/blob/v1.0.0/.github/public-contract/v0.18.0.json)
- **Verificação estática.** Após compilar o reator, execute `python3 -B .github/scripts/public_contract.py`. O verificador compara as declarações públicas do JAR e o modelo de configuração gerado pelo Quarkus com a referência versionada. Atualize essa referência a partir de um artefato publicado, após revisar as diferenças. [Verificador](https://github.com/pedropietro/quarkus-ipfs/blob/v1.0.0/.github/scripts/public_contract.py)
- **Verificação da atualização.** Em JVM 25 e Mandrel 25, a CI resolve a v0.18.0 com cache Maven vazio, grava os dados, encerra o gravador e reabre o mesmo volume `FILE` com a candidata e a mesma chave. O aceite exige igualdade do Peer ID, do inventário de CIDs, dos SHA-256 de blocos e arquivos e das listagens e buscas em diretórios planos e HAMT, em rede isolada e com Bitswap desligado. [Cenário de atualização](https://github.com/pedropietro/quarkus-ipfs/blob/v1.0.0/.github/central-consumer/upgrade-file.sh)

## Migração de aplicações da v0.18.0 com FILE

1. **Capture a referência.** Antes de encerrar a v0.18.0, registre o Peer ID, CIDs representativos, os SHA-256 dos arquivos e as entradas de diretórios planos e HAMT. Preserve a chave original no armazenamento de segredos. Se ela foi gerada na inicialização, recupere-a antes de encerrar o nó para manter o Peer ID.
2. **Faça um snapshot consistente.** Encerre a instância antiga, copie o volume inteiro, incluindo `blocks`, e retenha o artefato e a configuração da v0.18.0.
3. **Recompile e valide em homologação.** Após a disponibilização da v1.0.0, atualize a dependência e empacote a aplicação com `quarkus.ipfs.storage-type=FILE`. Use uma cópia gravável do snapshot em `quarkus.ipfs.storage-path` e forneça a mesma `quarkus.ipfs.identity-private-key` pelo armazenamento de segredos. Isole o nó de outros pares e desative Bitswap temporariamente. Compare o Peer ID com o valor registrado. Leia os CIDs originais para conferir os hashes e as entradas de diretório. Repita em JVM e nativo se operar nos dois modos.
4. **Troque a versão em produção.** Encerre a instância antiga antes de montar o volume na nova. Restaure as configurações normais de rede e Bitswap. Confira o Peer ID e os CIDs representativos antes de reabrir o tráfego.

**Rollback.** Encerre a v1.0.0 e guarde separadamente os dados escritos após o snapshot. Para voltar ao estado validado, restaure o snapshot e reinicie com o artefato, a configuração e a chave da v0.18.0. Confira o Peer ID e os CIDs de referência. [Guia de migração](https://github.com/pedropietro/quarkus-ipfs/blob/v1.0.0/docs/modules/ROOT/pages/migration-1.0.0.adoc)

## Conclusão da publicação

**Publicada em 2 de dezembro de 2026.** O workflow confirmou a publicação de `io.github.pedropietro:quarkus-ipfs:1.0.0` às 18h56, no horário de Brasília. O POM confirma as coordenadas, e o JAR está disponível no Maven Central. [Job de publicação](https://github.com/pedropietro/quarkus-ipfs/actions/runs/46967877149/job/143795291194) · [POM publicado](https://repo.maven.apache.org/maven2/io/github/pedropietro/quarkus-ipfs/1.0.0/quarkus-ipfs-1.0.0.pom) · [JAR publicado](https://repo.maven.apache.org/maven2/io/github/pedropietro/quarkus-ipfs/1.0.0/quarkus-ipfs-1.0.0.jar)

### Validação da tag com artefatos do reator

| Modo | Consumidor de blocos e HAMT | Consumidor Kubo por HTTPS | Atualização `FILE` da v0.18.0 | Evidência |
| --- | --- | --- | --- | --- |
| JVM 25 | Aprovado | Aprovado | Aprovada | [Job JVM 25](https://github.com/pedropietro/quarkus-ipfs/actions/runs/46967877149/job/143773901849) |
| Nativo com Mandrel 25 | Aprovado | Aprovado | Aprovada | [Job nativo](https://github.com/pedropietro/quarkus-ipfs/actions/runs/46967877149/job/143773901506) |

O job de build e testes em Java 21 também foi aprovado. A matriz executa os cenários de consumidor JVM e de atualização `FILE` em Java 25. [Job Java 21](https://github.com/pedropietro/quarkus-ipfs/actions/runs/46967877149/job/143773901947) · [Workflow de build](https://github.com/pedropietro/quarkus-ipfs/blob/v1.0.0/.github/workflows/build.yml)

### Validação com o artefato do Maven Central

| Modo | Cenário padrão | Cenário `kubo-https` |
| --- | --- | --- |
| JVM | Aprovado às 18h57 | Aprovado às 18h58 |
| Nativo com Mandrel 25 | Aprovado às 19h01 | Aprovado às 19h06 |

Os quatro testes resolveram o artefato publicado no Maven Central em caches Maven vazios independentes. Os horários da tabela seguem o horário de Brasília. O cenário padrão cobre blocos por CID e UnixFS HAMT. O cenário `kubo-https` cobre leitura e importação autenticadas, rejeição HTTP 413, cancelamento com a fonte pausada e rotação da CA. [Job dos consumidores publicados](https://github.com/pedropietro/quarkus-ipfs/actions/runs/46967877149/job/143795291194) · [Procedimento do consumidor](https://github.com/pedropietro/quarkus-ipfs/blob/v1.0.0/docs/publishing-central.md#publish-a-tagged-release-manually)

**Aceite concluído.** O workflow de publicação terminou com sucesso, e o job registrou a conclusão às 19h06. [Execução Publish v1.0.0](https://github.com/pedropietro/quarkus-ipfs/actions/runs/46967877149)
