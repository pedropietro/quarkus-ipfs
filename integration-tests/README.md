# Testes de integração

## Visão geral

O módulo Maven `quarkus-nabu-integration-tests` empacota uma aplicação consumidora da extensão com Quarkus REST e SmallRye Health. O POM pai inclui o módulo pelo perfil `it` quando `performRelease` está ausente ou tem valor diferente de `true`. [POM do módulo](./pom.xml) · [POM raiz](../pom.xml)

## Subdiretórios e limites

- A [árvore de fontes](./src/README.md) contém a aplicação e os testes. O [contrato REST](./src/main/java/io/quarkiverse/ipfs/it/README.md) mapeia os recursos IPFS, IPNS, UnixFS e Kubo.
- Os testes cobrem operações de bloco, Bitswap, publicação e resolução IPNS, compatibilidade UnixFS, streaming Kubo, prontidão, métricas e o uso da API a partir de transações JTA. [Suíte Java](./src/test/java/io/quarkiverse/ipfs/it/IpfsResourceTest.java) · [Teste transacional](./src/test/java/io/quarkiverse/ipfs/it/TransactionalAddFileTest.java) · [Roteiro de validação](../README.pt-BR.md#validação-da-extensão)

## Interface

- `IpfsResource` serve operações de bloco e identidade em `/ipfs`. Os recursos `/ipns`, `/unixfs` e `/kubo` exercitam os respectivos serviços da extensão. [Contrato REST](./src/main/java/io/quarkiverse/ipfs/it/README.md)

## Invariantes

- A aplicação usa `quarkus.ipfs.run-bitswap=false`, habilita o cliente Kubo e desabilita os Dev Services do IPFS. As leituras locais de bloco funcionam sem troca de blocos via Bitswap. No perfil `%prod`, o nó embutido usa `storage-type=FILE` com `storage-path=target/ipfs-test-blocks`. No perfil `%test`, a aplicação configura H2 para os testes transacionais. [Configuração de integração](./src/main/resources/application.properties)
- O perfil Maven `test-micrometer` fornece a dependência do registro Prometheus. A propriedade `-Dipfs.test.without-micrometer` desativa esse perfil. O perfil `native-image`, ativado com `-Dnative`, configura o executável para o Failsafe. [POM de integração](./pom.xml)

## Efeitos colaterais

- As rotas de gravação alteram o armazenamento do nó embutido ou do serviço Kubo, conforme o recurso chamado. No perfil `%prod`, os blocos do nó embutido ficam em disco. [Contrato REST](./src/main/java/io/quarkiverse/ipfs/it/README.md) · [Configuração de integração](./src/main/resources/application.properties)

## Verificação

Com JDK 21 ou superior, execute `.\mvnw.cmd -B clean verify` no PowerShell ou `bash ./mvnw -B clean verify` no Linux e no macOS. O guia descreve as verificações com imagem nativa e com Kubo. [Validação da extensão](../README.pt-BR.md#validação-da-extensão)
