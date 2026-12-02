# Contrato público do Quarkus IPFS

A v0.18.0 publicada é a referência inicial. Este contrato define a compatibilidade que o projeto pretende manter até a primeira versão estável e nas atualizações dentro de uma mesma versão principal.

## APIs CDI

| Beans disponíveis para injeção | Condição de disponibilidade |
| --- | --- |
| `IpfsClient`, `BlockService`, `DagService`, `IpnsService`, `SwarmService`, `IpfsNodeInfo` e `EmbeddedIpfs` | Nó embutido habilitado por `quarkus.ipfs.enabled`. |
| `KuboClient` | `quarkus.ipfs.kubo.enabled=true`. Pode ser usado com o nó embutido desabilitado. |

As aplicações podem injetar esses beans com o qualificador padrão. O contrato inclui suas assinaturas públicas, tipos de retorno genéricos, os records de entrada e listagem e as exceções públicas `BlockFetchException` e `KuboRequestException`. `IpfsClient.getNode()` expõe a mesma instância que o CDI fornece por `EmbeddedIpfs`. `IpfsNodeInfo` e `SwarmService` refletem a identidade desse nó.

A leitura por CID, o layout dos vetores UnixFS publicados e o alcance dos prazos e do cancelamento seguem os contratos dos serviços. Os testes de execução cobrem esses comportamentos. Para importar arquivos, o chamador conserva a posse do stream. O cancelamento impede novas leituras de chunks e uma leitura já iniciada pode terminar. [Contrato UnixFS HAMT](./unixfs-hamt-write.md)

## Fronteira com Nabu e bibliotecas de IPFS

O ponto de integração com o Nabu inclui a injeção de `EmbeddedIpfs` e a assinatura de `IpfsClient.getNode()`. As assinaturas públicas que expõem `Cid`, `Cid.Codec`, `PeerId` ou `PrivKey` também fazem parte da fronteira. As operações internas dessas bibliotecas, classes de armazenamento, detalhes de libp2p e métodos obtidos ao navegar no objeto `EmbeddedIpfs` seguem a compatibilidade das dependências upstream. Prefira os serviços da extensão para operações que eles já oferecem.

Recorders, processadores de build, classes internas de Health e métricas e interfaces Java de mapeamento de configuração têm papel de implementação. A disponibilidade de Health e métricas segue as propriedades e as capacidades opcionais instaladas. A garantia para configuração é sobre as chaves e os efeitos documentados.

## Configuração

O contrato cobre as chaves `quarkus.ipfs.*` publicadas, incluindo nomes de variáveis de ambiente, tipo, opcionalidade, padrão, valores aceitos e fase de leitura. O [modelo de referência](../../.github/public-contract/v0.18.0.json) lista as 21 chaves da v0.18.0. Efeitos definidos em código seguem a documentação e os testes de execução, como a precedência de `swarm-addresses` sobre a porta de Dev Services e o uso da identidade configurada quando presente. [Guia de configuração](../modules/ROOT/pages/index.adoc)

## Evolução e validação

- Atualizações compatíveis podem acrescentar métodos, valores de enum de configuração e chaves opcionais ou com valor padrão. Ao depreciar uma API ou chave, registrar a alternativa e a versão da depreciação. A remoção ou alteração incompatível exige uma versão principal e um guia de migração. Isso se aplica também às entradas legadas já depreciadas, como `addFile(String, InputStream)` e `quarkus.ipfs.devservices.shared`.
- Após compilar o reator, execute `python3 -B .github/scripts/public_contract.py`. A CI compara as declarações e os membros públicos do JAR produzido com a referência extraída do [JAR publicado](https://repo.maven.apache.org/maven2/io/github/pedropietro/quarkus-ipfs/0.18.0/quarkus-ipfs-0.18.0.jar). A referência registra o SHA-256 daquele artefato. O verificador também compara o modelo de configuração gerado pelo Quarkus.
- A referência só avança a partir de um artefato publicado e com revisão das diferenças. O comando `python3 -B .github/scripts/public_contract.py --candidate caminho/do/runtime.jar --record VERSAO` imprime a referência para revisão. A checagem de assinaturas e metadados é complementada pela suíte que executa o JAR e o binário nativo, incluindo a verificação de disponibilidade CDI e identidade do nó.

## Atualização de um volume FILE

O teste de atualização resolve a v0.18.0 do Maven Central com cache vazio e grava um arquivo vazio, um de bloco único, um multibloco e diretórios plano e HAMT. Depois de encerrar o gravador, inicia a candidata com o mesmo volume e a mesma chave descartável. A CI compara Peer ID, CIDs, SHA-256 dos blocos e arquivos e as listagens e buscas por nome. Os dois processos usam Bitswap desligado em uma rede isolada. [Cenário de atualização](../../.github/central-consumer/upgrade-file.sh)
