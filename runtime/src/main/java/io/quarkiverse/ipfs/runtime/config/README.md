# Configuração do IPFS

## Visão geral

As interfaces SmallRye Config definem a configuração do nó embutido, de Dev Services e do cliente Kubo.

## Interface

| Mapeamento | Fase e prefixo | Propriedades e padrões |
| --- | --- | --- |
| [`IpfsBuildTimeConfig`](./IpfsBuildTimeConfig.java) | `BUILD_AND_RUN_TIME_FIXED` · `quarkus.ipfs` | `enabled=true`, `health-enabled=true`, `metrics-enabled=true`, `storage-type=RAM`, `kubo.enabled=false` e `kubo.health-enabled=false`. |
| [`IpfsDevServicesConfig`](./IpfsDevServicesConfig.java) | `BUILD_AND_RUN_TIME_FIXED` · `quarkus.ipfs.devservices` | `enabled=true`, `port=0` e `shared=true`. A opção `shared` está obsoleta e sem efeito. |
| [`IpfsRuntimeConfig`](./IpfsRuntimeConfig.java) | `RUN_TIME` · `quarkus.ipfs` | `provide-blocks=false`, `run-bitswap=true` e `async-bootstrap=true`. `swarm-addresses`, `bootstrap-addresses`, `identity-private-key` e `storage-path` são opcionais no mapeamento. |
| [`IpfsRuntimeConfig.KuboConfig`](./IpfsRuntimeConfig.java) | `RUN_TIME` · `quarkus.ipfs.kubo` | `api-url=http://127.0.0.1:5001`, `timeout=PT30S`, `bearer-token` opcional e `tls-configuration-name` opcional. |

## Invariantes

- `storage-type=RAM` usa memória. `storage-type=FILE` exige `storage-path` e acesso de leitura e escrita ao diretório `blocks` criado nessa localização. [Seleção de armazenamento](../IpfsRecorder.java)
- Em desenvolvimento ou teste, quando Dev Services estão ativos, `devservices.port` fornece a porta de escuta padrão. Nos demais casos, a porta padrão é `0`. O recorder usa TCP no loopback para o endereço padrão e dá prioridade à lista explícita de `swarm-addresses`. [Processador](../../../../../../../../../deployment/src/main/java/io/quarkiverse/ipfs/deployment/IpfsProcessor.java) · [Recorder](../IpfsRecorder.java)
- O recorder lê os pares de bootstrap e a chave privada em Base64 quando configurados. Sem chave, gera a identidade. Com `run-bitswap=false`, a leitura de blocos fica restrita ao armazenamento local. Com `async-bootstrap=true`, a inicialização pula a atualização síncrona inicial da tabela de roteamento DHT. [Configuração](./IpfsRuntimeConfig.java) · [Recorder](../IpfsRecorder.java)
- O cliente Kubo e suas métricas são registrados quando o cliente externo está habilitado. A exportação de métricas exige `metrics-enabled=true` e a capacidade Micrometer. [KuboProcessor](../../../../../../../../../deployment/src/main/java/io/quarkiverse/ipfs/deployment/KuboProcessor.java)

## Efeitos colaterais

- O recorder abre o endereço de escuta configurado e pode criar diretórios para persistência de blocos. O cliente Kubo usa a URL, as credenciais e a configuração TLS para as requisições ao serviço externo. [Recorder](../IpfsRecorder.java) · [KuboClient](../KuboClient.java)

## Verificação

Use os comandos da [validação da extensão](../../../../../../../../../README.pt-BR.md#validação-da-extensão).
