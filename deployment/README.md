# Módulo deployment

## Visão geral

O artefato `quarkus-nabu-deployment` integra a extensão ao build do Quarkus. Seus processadores registram os beans CDI, agendam a inicialização do nó e integram o cliente Kubo, a prontidão, as métricas e o suporte à imagem nativa. [POM do módulo](./pom.xml)

## Subdiretórios e limites

- [Fontes de deployment](./src/README.md) é o índice da árvore de código.
- O pacote dos processadores descreve o registro do nó embutido, a seleção da porta em Dev Services e a habilitação do cliente HTTP externo. [Contrato dos processadores](./src/main/java/io/quarkiverse/ipfs/deployment/README.md)

## Interface

- `IpfsProcessor` registra os serviços do nó embutido e agenda sua inicialização em `RUNTIME_INIT`. `KuboProcessor` registra o cliente para um nó Kubo externo.
- `IpfsHealthProcessor` integra as verificações de prontidão do nó embutido e do Kubo ao SmallRye Health. `IpfsNativeProcessor` contribui com a configuração da imagem nativa.

## Invariantes

- `quarkus.ipfs.enabled` e `quarkus.ipfs.kubo.enabled` controlam o nó embutido e o cliente externo de forma independente.

## Efeitos colaterais

- `IpfsProcessor` seleciona a porta padrão considerando o modo de execução e a configuração de Dev Services. `IpfsRecorder` inicia o nó e registra sua parada no ciclo de vida do Quarkus. [Runtime](../runtime/README.md)

## Verificação

Use os comandos da [validação da extensão](../README.pt-BR.md#validação-da-extensão).
