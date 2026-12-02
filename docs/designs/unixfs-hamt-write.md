# Contrato de gravação UnixFS HAMT

## API da v0.17.0

- `DagService.makeHamtDirectory(Map<String, DirectoryLink> entries)` retorna um `CompletableFuture<String>` com o CID raiz somente após gravar todos os shards. Uma sobrecarga recebe o `fanout`. O padrão é 256 e os valores admitidos são potências de dois de 8 a 1024. O mesmo fanout vale para todo o diretório.
- Cada chave é um único nome de entrada. Reutilizar a validação de nomes UnixFS existente, que rejeita nomes vazios, `.`, `..`, barra, NUL e strings que não podem ser codificadas em UTF-8. O hash e o link usam os bytes UTF-8 do nome fornecido, sem normalização Unicode nem transformação por locale.
- `DirectoryLink(String cid, long tsize)` carrega um CID válido (v0 ou v1) e o tamanho cumulativo do DAG referenciado, entre zero e `Long.MAX_VALUE`. O chamador fornece o valor. O gravador pode montar links para blocos ausentes e dispensa qualquer leitura local ou remota dos alvos para inferir o tamanho.
- O método escolhido pelo chamador define o formato, inclusive para mapas vazios. `makeDirectory(Map<String, String>)` mantém a codificação plana atual. Os métodos de leitura aceitam diretórios planos, HAMT e os CIDs legados já suportados.

## Composição de diretórios na v0.18.0

`addFileWithSize(InputStream)` retorna o CID e o tamanho cumulativo do arquivo já calculado pelo importador. `makeHamtDirectoryWithSize(Map<String, DirectoryLink>)` retorna os mesmos dados para a raiz HAMT. A sobrecarga com `int fanout` seleciona o fanout. O `DirectoryLink` retornado pode ser usado diretamente como entrada de um diretório pai.

```java
var file = dag.addFileWithSize(input).join();
var nested = dag.makeHamtDirectoryWithSize(Map.of("arquivo.bin", file)).join();
var root = dag.makeHamtDirectoryWithSize(Map.of("subdiretório", nested)).join();
```

O tamanho inclui os bytes serializados dos blocos, contando cada link quando um CID se repete. Os métodos que retornam apenas o CID continuam disponíveis. O chamador continua dono do stream. Cancelar o future da importação impede a próxima leitura de chunk. Uma leitura já iniciada pode terminar.

## Codificação e Tsize

1. Aplicar `murmur3-x64-64` (`0x22`, semente zero) aos bytes do nome, usando a primeira palavra de 64 bits de Murmur3 x64-128. Consumir o hash do bit mais significativo ao menos significativo em grupos de `log2(fanout)` bits. Entradas no mesmo bucket formam um subshard, onde o próximo grupo decide a posição. Se os grupos completos se esgotarem antes de separar as entradas, falhar sem gravar uma raiz parcial.
2. Ordenar os links pelo número do bucket. Cada prefixo é hexadecimal maiúsculo, preenchido com zeros até atingir o número de dígitos de `fanout - 1`. O link estrutural tem apenas o prefixo. A folha tem o prefixo seguido pelo nome original. A ordem gravada independe da ordem de iteração do mapa.
3. Codificar cada shard em DAG-PB com CIDv1 e SHA-256. Gravar `Links` (campo 2) antes de `Data` (campo 1). No metadado UnixFS, gravar `Type=5`, o bitmap quando houver buckets ocupados, `hashType=0x22` e `fanout`. Para obter os bytes do bitmap do Kubo, interpretar o bucket zero como o bit menos significativo do último byte e remover os bytes zero à esquerda. O shard vazio omite o campo do bitmap.
4. Em cada `PBLink`, escrever `Hash` (campo 1, CID em bytes), `Name` (campo 2, prefixo com ou sem sufixo) e `Tsize` (campo 3, varint sem sinal). O campo `Tsize` está presente para todas as folhas e subshards, inclusive quando vale zero. Para um bloco raw, o tamanho cumulativo é o comprimento do bloco. Para DAG-PB, é o comprimento do bloco serializado mais a soma de `Tsize` de todos os links. Cada link conta, mesmo quando outro nome referencia o mesmo CID.
5. Calcular os tamanhos e serializar os shards de baixo para cima. Rejeitar entradas inválidas e estouro das somas, inclusive o tamanho cumulativo da raiz. Persistir os filhos antes da raiz e propagar falhas de armazenamento. Se a gravação falhar, os blocos já persistidos podem permanecer disponíveis pelo CID.

[UnixFS HAMT e Tsize](https://specs.ipfs.tech/unixfs/) · [DAG-PB](https://ipld.io/specs/codecs/dag-pb/spec/) · [HAMT no Boxo](https://github.com/ipfs/boxo/blob/main/ipld/unixfs/hamt/hamt.go) · [Bytes do bitmap](https://github.com/ipfs/go-bitfield/blob/master/bitfield.go)

## Vetores de referência

| Vetor | Fanout | Cobertura |
| --- | ---: | --- |
| `unicode` | 8 | Os nomes `ação 世界 🐘 25.txt` e `ação 世界 🐘 28.txt` compartilham o caminho de buckets `6/0/2/6` e divergem no quinto nível. `cópia.txt` compartilha o CID da primeira entrada. `vazio.txt` tem `Tsize=0`. `árvore.txt` tem 40 bytes de conteúdo e `Tsize=184`. |
| `wide` | 256 | As mesmas entradas com o fanout padrão. Fixa prefixos de dois dígitos, subshard e bitmap de múltiplos bytes. |
| `empty` | 256 | Raiz HAMT sem links nem bitmap. O bloco tem 9 bytes e seria referenciado com `Tsize=9`. |

Os [arquivos TSV](../../integration-tests/src/test/resources/unixfs-hamt/) são UTF-8. `roots.tsv` contém caso, fanout, CID raiz e profundidade em shards (incluindo a raiz). `entries.tsv` contém caso, nome, CID alvo e Tsize da folha. `blocks.tsv` contém caso, CID e bytes em hexadecimal. Um hífen representa um bloco raw de zero bytes.

Os vetores preenchidos foram obtidos com Kubo 0.43.1. O teste de integração recalcula os tamanhos pelos blocos dos vetores, confere bytes e CIDs no BlockService e verifica as duas formas de listagem e a busca no DagService. O teste também confere os bytes e CIDs gerados pelo gravador para todos os shards nas duas ordens de entrada.

O cenário de interoperabilidade do CI grava diretórios via `DagService`, copia os blocos pelo CID para um Kubo offline e compara `ipfs ls` e `ipfs resolve` com as entradas originais para fanout 8 e 256. Ao buscar uma entrada dentro do HAMT vazio, o Kubo 0.43.1 informa que o campo `Data` do bitmap está ausente. A listagem continua vazia e a raiz pode ser resolvida pelo seu nome no diretório pai. [Cenário UnixFS com Kubo](../../integration-tests/src/test/scripts/kubo-unixfs.sh)

O cenário de persistência grava esse vetor em `FILE` e simula uma falha no destino de um subshard. A nova tentativa produz os mesmos CIDs, `Tsize` e blocos de uma gravação limpa. Após reiniciar com o mesmo volume e Bitswap desligado, o teste confere a listagem, a busca e os bytes de um arquivo aninhado. [Cenário de persistência](../../integration-tests/src/test/scripts/unixfs-hamt-file.sh)

Em um repositório Kubo limpo (`ipfs init --profile=test`), executar em um shell UTF-8. A imagem utilizada foi `ipfs/kubo:v0.43.1@sha256:b293923d66e490e70ced64df42ea7a6cf7eac2740e3fb29101df18070fa7be48`.

```sh
mkdir d
printf x > 'd/ação 世界 🐘 25.txt'
printf y > 'd/ação 世界 🐘 28.txt'
printf x > 'd/cópia.txt'
printf 0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcd > 'd/árvore.txt'
: > 'd/vazio.txt'

for fanout in 8 256; do
    root=$(ipfs add -Qr --pin=false --cid-version=1 --raw-leaves \
        --chunker=size-16 --max-directory-links=4 --max-hamt-fanout="$fanout" d)
    ipfs ls "$root"
    for cid in "$root" $(ipfs refs -r -u "$root"); do
        printf '%s\t' "$cid"
        ipfs block get "$cid" | od -An -tx1 | tr -d ' \n'
        printf '\n'
    done
done

# O importador do Kubo gera um diretório plano para um diretório vazio.
# Inserir o shard mínimo explicitamente e confirmar CID, metadados e listagem.
empty=$(printf '\012\007\010\005\050\042\060\200\002' | ipfs block put --cid-codec=dag-pb)
printf '%s\n' "$empty"
ipfs dag get "$empty"
ipfs ls "$empty"
```

Consultar `ipfs dag get <cid-do-shard>` para o `Tsize` dos links. A coluna de tamanho exibida por `ipfs ls` para um arquivo mostra os bytes de conteúdo.
