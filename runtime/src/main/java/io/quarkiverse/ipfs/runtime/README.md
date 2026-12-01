# Serviços e ciclo de vida do IPFS

## Visão geral

O pacote reúne os serviços CDI do nó IPFS embutido, o cliente HTTP para um nó Kubo externo e o ciclo de vida dessas integrações.

## Interface

| Tipo | Operações |
| --- | --- |
| [`IpfsClient`](./IpfsClient.java) | `getNode()` devolve o `EmbeddedIpfs` injetado. |
| [`BlockService`](./BlockService.java) | `put()` grava um bloco e devolve seu CID. `get()` consulta o armazenamento local e pode buscar via Bitswap. `getLocal()`, `has()`, `remove()` e `listAll()` operam no armazenamento local. |
| [`DagService`](./DagService.java) | `addFile(InputStream)` importa arquivos e devolve o CID raiz. `getFile()` devolve os bytes em memória, e `writeFile()` os grava no stream do chamador. `makeDirectory()` grava um mapa de nomes para CIDs. `listDirectory()` devolve os nomes, e `listDirectoryEntries()`, os pares de nome e CID. |
| [`IpnsService`](./IpnsService.java) | `publish()` publica sob a identidade local e devolve a contagem de pares informada pelo Nabu. `resolve()` consulta um nome pelo `PeerId`, e `getLocalIpnsName()` devolve o identificador local em Base58. |
| [`SwarmService`](./SwarmService.java) | `connect()` recebe um multiendereço. `disconnect()` recebe um `PeerId` em Base58. `listPeers()`, `getSwarmAddresses()` e `getLocalPeerId()` consultam o estado local. |
| [`KuboClient`](./KuboClient.java) | `getBlock()`, `listDirectory()`, `writeFile()` e `addFile()` consultam ou gravam conteúdo no nó Kubo configurado. O cliente é registrado com `quarkus.ipfs.kubo.enabled=true`. |
| [`IpfsRecorder`](./IpfsRecorder.java) | `start()` constrói e inicia o nó. `nodeInfo()` extrai sua chave privada e seu `PeerId` para o bean `IpfsNodeInfo`. |

- [Configuração](./config/README.md) documenta as propriedades consumidas pelo nó e pelo cliente Kubo.
- [Prontidão](./health/README.md) descreve os checks do nó embutido e do cliente externo.
- [Imagem nativa](./graal/README.md) documenta o provedor dnsjava inativo.

## Invariantes

- Os serviços de blocos, UnixFS, IPNS e Kubo usam um executor gerenciado com limpeza do contexto de transação JTA. `BlockService` reporta falhas de decodificação de CID no `CompletableFuture`, com `IllegalArgumentException`. `get()` usa `NoSuchElementException` para bloco ausente e `BlockFetchException` para falha na busca via Bitswap. `getLocal()` devolve um `Optional` vazio se o bloco estiver ausente localmente. [BlockService](./BlockService.java) · [DagService](./DagService.java) · [IpnsService](./IpnsService.java) · [KuboClient](./KuboClient.java)
- A importação UnixFS lê o stream em blocos de 256 KiB. Arquivos de um bloco usam o codec `Raw`. Arquivos maiores usam DAG-PB com até 174 links ordenados por nó de arquivo. A sobrecarga `addFile(String, InputStream)` está obsoleta e ignora o nome. `makeDirectory()` ordena as entradas pelos bytes UTF-8 dos nomes e grava o diretório, de modo que o CID independe da ordem de iteração do mapa. [Importação](./DagService.java) · [Codificação UnixFS](./UnixFs.java)
- `writeFile()` percorre os blocos na ordem do arquivo. `listDirectoryEntries()` devolve uma lista imutável das entradas diretas. Para diretórios HAMT, busca os shards estruturais. As duas APIs de listagem compartilham o prazo configurado por `quarkus.ipfs.directory-listing-timeout` (30 segundos por padrão). Cancelar o future impede novas buscas de shards. Uma requisição Bitswap já em trânsito pode terminar. [DagService](./DagService.java)
- `IpnsService.publish()` recebe do chamador uma sequência crescente e a validade em horas. `resolve()` usa `minResults` e completa o futuro com falha quando a consulta fica sem resultados. [IpnsService](./IpnsService.java)
- `SwarmService.connect()` e `disconnect()` interpretam o multiendereço e o `PeerId` antes de devolver o futuro. Exceções dessa etapa são síncronas. `disconnect()` fecha as conexões do par informado, e `listPeers()` devolve IDs distintos em Base58. [SwarmService](./SwarmService.java)

## Efeitos colaterais

- Em `RAM`, os blocos ficam em memória. Em `FILE`, o recorder cria o diretório `blocks` dentro de `storage-path`. Os registros DHT ficam em memória em ambos os modos. O recorder registra a parada do nó no desligamento e aguarda até dez segundos pela conclusão. [IpfsRecorder](./IpfsRecorder.java) · [PersistentBlockstore](./PersistentBlockstore.java)
- `BlockService.put()` e `remove()` modificam o armazenamento local. `get()` grava localmente um bloco recuperado via Bitswap. A importação de arquivos pode deixar blocos gravados se uma etapa posterior falhar. Uma falha em `writeFile()` pode deixar bytes parciais no stream de saída. O chamador mantém os streams abertos até a conclusão e é responsável pelo fechamento. [BlockService](./BlockService.java) · [DagService](./DagService.java)
- `IpnsService` consulta ou publica registros na DHT. `SwarmService` abre ou fecha conexões libp2p. `KuboClient` envia requisições HTTP ao serviço externo e fecha seus transportes na destruição do bean. [IpnsService](./IpnsService.java) · [SwarmService](./SwarmService.java) · [KuboClient](./KuboClient.java)

## Verificação

Use os comandos da [validação da extensão](../../../../../../../../README.pt-BR.md#validação-da-extensão).
