# Arquitetura

## Alvos do projeto

- Minecraft Bedrock 1.26.70 e 1.26.71.
- Protocolo alvo declarado: 2259.
- Java 25.
- Gradle 9.2.1.
- Implementação independente, sem PocketMine-MP, Nukkit ou PowerNukkitX como base de execução.

O número de protocolo é um alvo de desenvolvimento. Não representa compatibilidade implementada enquanto `network` e `bedrock-protocol` não forem concluídos e testados.

## Regras de dependências

- `server` depende de `core` e `console`.
- `core` depende de `events`, `scheduler`, `command`, `network` e `configuration`.
- `command` depende de `permission`.
- `console` depende de `command`.
- Módulos de rede e protocolo não devem depender de `server`.
- Módulos de jogabilidade não devem depender de implementações de transporte.
- Dependências circulares são proibidas.

## Módulos

| Módulo | Finalidade | Estado nesta etapa |
| --- | --- | --- |
| `core` | Ciclo de vida e composição do servidor | Implementado |
| `server` | Ponto de entrada e console do processo | Implementado |
| `network` | Transporte, sessões e rede Bedrock | Sessões, PacketReader/Writer e PacketRouter implementados; transporte, NetherNet e protocolo completo pendentes |
| `bedrock-protocol` | Pacotes e serialização do protocolo | Declarado |
| `bedrock-codec` | Codecs binários de dados | Declarado |
| `bedrock-data` | Dados e mapeamentos do protocolo | Declarado |
| `world` | Mundos, chunks, persistência e dimensões | Mundos, chunks, dimensões, tempo, clima, spawn e persistência binária implementados |
| `world-generation` | Geradores de chunks | Gerador planar implementado; interface para geradores customizados |
| `entity` | Entidades, metadata e comportamento | Registro, ciclo de vida, metadata, atributos, movimento, snapshots, MoveTowardsTargetAI e PatrolAI implementados; IA avançada e persistência em arquivo pendentes |
| `player` | Sessões e estado de jogadores | Player session, GameMode e PlayerRegistry implementados |
| `inventory` | Inventários e pilhas | Slots, adição e remoção implementados; regras survival/creative pendentes |
| `block` | Registro e interação de blocos | Registro, estados, propriedades e break/place implementados |
| `item` | Registro, componentes e itens | Registro, stacks, dano, encantamentos e repair implementados |
| `command` | Comandos, aliases e despacho | Implementado |
| `permission` | Permissões e grupos | Implementado |
| `resource-pack` | Descoberta e distribuição de resource packs | Descoberta, manifest reading e texture discovery implementados; distribuição pendente |
| `behavior-pack` | Descoberta e carregamento de behavior packs | Descoberta, manifest reading e script discovery implementados; script runtime pendente |
| `forms` | SimpleForm, ModalForm e CustomForm | Implementado |
| `scoreboard` | Scoreboards e objetivos | Implementado |
| `scripting` | Ciclo de vida de scripts | Declarado |
| `plugin-api` | API Java de plugins | Plugin lifecycle implementado; plugin loader pendente |
| `plugin-loader` | Descoberta e ciclo de vida de plugins | Declarado |
| `php-runtime` | Runtime e ponte PHP | Declarado |
| `javascript-api` | Runtime e API JavaScript | Declarado |
| `storage` | Persistência transversal | Implementado |
| `configuration` | Configurações do servidor | Implementado |
| `console` | Sender e logging de console | Implementado |
| `scheduler` | Tarefas síncronas e assíncronas | Implementado |
| `events` | Barramento de eventos | Implementado |
| `utilities` | Pré-condições e utilidades transversais | Implementado |

## Testes

Cada subsistema implementado possui testes unitários. Testes de rede, serialização, worlds e runtimes serão adicionados junto com suas implementações.
