# Verificação de prontidão do IPFS

## Visão geral

SmallRye Health integra a prontidão local do nó IPFS embutido e a prontidão do serviço Kubo externo. [Registro dos checks](../../../../../../../../../deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsHealthProcessor.java)

## Interface

- `IpfsHealthCheck.call()` retorna uma resposta chamada `ipfs`, consultando os endereços de escuta do `EmbeddedIpfs`. [IpfsHealthCheck](./IpfsHealthCheck.java)
- `KuboHealthCheck.call()` faz uma verificação assíncrona do serviço externo e retorna uma resposta chamada `kubo`. [KuboHealthCheck](../KuboHealthCheck.java)

## Invariantes

- O check local é registrado com `quarkus.ipfs.enabled=true`, `quarkus.ipfs.health-enabled=true` e a capacidade SmallRye Health. O check externo exige `quarkus.ipfs.kubo.enabled=true`, `quarkus.ipfs.kubo.health-enabled=true` e a mesma capacidade. [IpfsHealthProcessor](../../../../../../../../../deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsHealthProcessor.java)
- O check local retorna `UP` quando encontra endereços de escuta. A resposta inclui `peerId` em Base58 e `addresses` como texto separado por vírgulas. Sem endereços, retorna `DOWN` com `reason=no-listen-addresses`. Quando a inspeção lança uma exceção de runtime, retorna `DOWN` com `reason=node-inspection-failed`. [IpfsHealthCheck](./IpfsHealthCheck.java)

## Efeitos colaterais

- O check local consulta endereços de escuta e `PeerId`. O check do Kubo faz uma requisição de versão ao serviço externo. [IpfsHealthCheck](./IpfsHealthCheck.java) · [KuboClient](../KuboClient.java)

## Verificação

Use os comandos da [validação da extensão](../../../../../../../../../README.pt-BR.md#validação-da-extensão).
