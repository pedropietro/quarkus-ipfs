# Compatibilidade com imagem nativa

## Visão geral

O pacote fornece um substituto inativo para provedores de configuração do dnsjava que dependem de APIs de plataforma indisponíveis. No build nativo, `IpfsNativeProcessor.skipUnavailableDnsProviders()`, no módulo `deployment`, troca a instanciação desses provedores no construtor de `ResolverConfig`.

## Interface

- [`DisabledDnsResolverConfigProvider`](./DisabledDnsResolverConfigProvider.java) implementa `ResolverConfigProvider` por meio de `isEnabled()`, `initialize()`, `servers()` e `searchPaths()`.

## Invariantes

- `DisabledDnsResolverConfigProvider.isEnabled()` retorna `false`. `servers()` e `searchPaths()` retornam listas vazias e imutáveis.

## Efeitos colaterais

- `DisabledDnsResolverConfigProvider.initialize()` tem corpo vazio.

## Verificação

Para exercitar a substituição dos provedores DNS, execute o build e os testes de integração com `-Dnative` em Linux com Docker. [Comando de validação nativa](../../../../../../../../../README.pt-BR.md#validação-da-extensão)
