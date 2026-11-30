# Recursos REST de integração IPFS

## Visão geral

A aplicação expõe a API do nó embutido em `/ipfs`, nomes em `/ipns`, arquivos e diretórios UnixFS em `/unixfs` e operações sobre o Kubo externo em `/kubo`. [IpfsResource](./IpfsResource.java) · [IpnsResource](./IpnsResource.java) · [UnixFsResource](./UnixFsResource.java) · [KuboResource](./KuboResource.java)

## Interface

| Método e rota | Resposta | Implementação |
| --- | --- | --- |
| `GET /ipfs` | Texto simples `Hello ipfs`. | [hello](./IpfsResource.java#L50-L54) |
| `GET /ipfs/node/peer-id` | Identificador do nó em Base58, como texto simples. | [peerId](./IpfsResource.java#L56-L61) |
| `POST /ipfs/block` | Recebe `application/octet-stream` e devolve o CID em texto simples. | [putBlock](./IpfsResource.java#L63-L70) |
| `GET /ipfs/block/{cid}` | Devolve os bytes como `application/octet-stream`. Retorna HTTP 400 para CID inválido e HTTP 404 para bloco ausente. | [getBlock](./IpfsResource.java#L72-L87) |
| `GET /ipfs/block/{cid}/has` | Presença do bloco no armazenamento local, como booleano em texto simples. | [hasBlock](./IpfsResource.java#L89-L94) |
| `DELETE /ipfs/block/{cid}` | HTTP 204 quando a remoção termina normalmente. | [removeBlock](./IpfsResource.java#L96-L101) |
| `GET /ipfs/block/list` | Representação textual da lista de CIDs locais. | [listBlocks](./IpfsResource.java#L103-L108) |

### Outros recursos de integração

- `/ipns` permite conectar pares para os testes, publicar um valor e resolver um nome. [IpnsResource](./IpnsResource.java)
- `/unixfs` testa importação e leitura de arquivos, inclusive por streaming, e criação e listagem de diretórios. [UnixFsResource](./UnixFsResource.java)
- `/kubo` testa leitura de blocos, importação e streaming de arquivos pelo cliente externo. [KuboResource](./KuboResource.java)

## Invariantes

- `IpfsResource.putBlock()` usa `Cid.Codec.DagCbor`. As operações de bloco aguardam a conclusão do futuro com `.get()`. `getBlock()` converte as causas `IllegalArgumentException` e `NoSuchElementException` em 400 e 404, respectivamente. [IpfsResource](./IpfsResource.java)

## Efeitos colaterais

- As chamadas de gravação e remoção sobre o nó embutido alteram seu armazenamento. As rotas do Kubo delegam as operações remotas ao `KuboClient`. [IpfsResource](./IpfsResource.java) · [KuboResource](./KuboResource.java)

## Verificação

Use os comandos da [validação da extensão](../../../../../../../../README.pt-BR.md#validação-da-extensão).
