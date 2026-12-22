# Arquitetura

## Alvos do projeto

- Minecraft Bedrock 1.26.70 e 1.26.71.
- Protocolo alvo declarado: 2259.
- Java 25.
- Gradle 9.2.1.
- Implementação independente, sem PocketMine-MP, Nukkit ou PowerNukkitX como base de execução.

O protocolo 2259 possui codec e cobertura de registro testados para os 244 IDs oficiais. Login, NetworkSettings, autenticação JWT, resource packs e transições de sessão têm implementação e testes de loopback. `WorldPlayerInitializer` gera o `StartGamePacket` 2259 (serializado no codec Cloudburst da versão 419), `SetSpawnPositionPacket` e `SetTimePacket` a partir do mundo e do estado real do player, com testes de serialização; o bootstrap do `PowerTodiumServer` cria o mundo padrão e monta `ClientSessionManager` com esse initializer antes de `PLAYER_SPAWN`, e o bridge de forms entrega `ModalFormRequestPacket`/`ModalFormResponsePacket` pelo mesmo manager. Nada disso equivale a certificação de compatibilidade com o cliente oficial, cujo teste de interoperabilidade ainda é pendente.

## Regras de dependências

- `server` depende de `core` e `console`.
- `core` depende de `events`, `scheduler`, `command`, `network`, `plugin-loader`, `php-runtime`, `javascript-api`, `configuration`, `world`, `player`, `block` e `forms`, e usa `world-generation` para o mundo padrão.
- `bedrock-protocol` depende de `bedrock-codec` e `bedrock-data`.
- `network` depende de `bedrock-protocol`, `world`, `player`, `block` e `forms`, além da biblioteca Cloudburst NetherNet; o inicializador de mundo/jogador e o bridge de forms usam esses módulos.
- `plugin-loader` depende de `plugin-api`; `php-runtime` depende dos serviços Java de comandos, eventos, players, worlds, scheduler e storage.
- `command` depende de `permission`.
- `console` depende de `command`.
- Módulos de rede e protocolo não devem depender de `server`.
- Módulos de jogabilidade não devem depender de implementações de transporte.
- Dependências circulares são proibidas.

## Módulos

| Módulo | Finalidade | Estado nesta etapa |
| --- | --- | --- |
| `core` | Ciclo de vida e composição do servidor | Implementado: mundo padrão, `WorldPlayerInitializer` e `ClientSessionManager` montados no bootstrap, `FormManager` compartilhado e bridge de forms de rede |
| `server` | Ponto de entrada e console do processo | Implementado |
| `network` | Transporte, sessões e rede Bedrock | Sessões, PacketReader/Writer, PacketRouter, NetherNet, pipeline Cloudburst, login/sessão, `WorldPlayerInitializer` e forms via `ModalFormRequestPacket`/`ModalFormResponsePacket` implementados; testes HTTP, WebRTC, login e forms em loopback |
| `bedrock-protocol` | Pacotes e serialização do protocolo | Protocolo 2259, registro de 244 IDs oficiais e API de encode/decode implementados |
| `bedrock-codec` | Codecs binários de dados | Frame v3, codecs Cloudburst e batches raw-ZLIB implementados |
| `bedrock-data` | Dados e mapeamentos do protocolo | Versões e constantes do protocolo 2259 implementados |
| `world` | Mundos, chunks, persistência e dimensões | Mundos, chunks, dimensões, tempo, clima, spawn e persistência binária implementados |
| `world-generation` | Geradores de chunks | Gerador planar implementado; interface para geradores customizados |
| `entity` | Entidades, metadata e comportamento | Registro, ciclo de vida, metadata, atributos, movimento, snapshots, MoveTowardsTargetAI e PatrolAI implementados; IA avançada e persistência em arquivo pendentes |
| `player` | Sessões e estado de jogadores | Player session, GameMode e PlayerRegistry implementados |
| `inventory` | Inventários e pilhas | Slots, adição e remoção implementados; regras survival/creative pendentes |
| `block` | Registro e interação de blocos | Registro, estados, propriedades, break/place e `BlockPropertyRegistry` data-driven (JSON) implementados |
| `item` | Registro, componentes e itens | Registro, stacks, dano, encantamentos e repair implementados |
| `command` | Comandos, aliases e despacho | Implementado |
| `permission` | Permissões e grupos | Implementado |
| `resource-pack` | Descoberta e distribuição de resource packs | Validação, dependências, ZIP/SHA-256, chunks e fluxo de respostas implementados |
| `behavior-pack` | Descoberta e carregamento de behavior packs | Descoberta, manifest reading, script discovery e carregamento via `javascript-api` implementados |
| `forms` | SimpleForm, ModalForm e CustomForm | Implementado com `FormJson` no schema Bedrock, `FormSenderProvider` e manager compartilhável |
| `scoreboard` | Scoreboards e objetivos | Implementado |
| `scripting` | Ciclo de vida de scripts | Declarado |
| `plugin-api` | API Java de plugins | Plugin lifecycle implementado |
| `plugin-loader` | Descoberta e ciclo de vida de plugins | Manifests, dependências, classloaders, unload e rollback implementados |
| `php-runtime` | Runtime e ponte PHP | PHP CLI persistente, namespace `todium`, ponte Java e scoreboards com limpeza por plugin implementados |
| `javascript-api` | Runtime e API JavaScript | QuickJS WebAssembly persistente, Behavior Pack loading e subconjunto CommonJS de `@minecraft/server` com players, blocos, weather, spawn, entities, dynamic properties, itens/enchants, inventários, forms `@minecraft/server-ui` com Promise e cancelamento de tarefas implementados; API oficial completa não claimada |
| `storage` | Persistência transversal | Implementado |
| `configuration` | Configurações do servidor | Implementado |
| `console` | Sender e logging de console | Implementado |
| `scheduler` | Tarefas síncronas e assíncronas | Implementado |
| `events` | Barramento de eventos | Implementado |
| `utilities` | Pré-condições e utilidades transversais | Implementado |

## Testes

Cada subsistema implementado possui testes. A suíte inclui cobertura dos 244 IDs oficiais, round-trips de pacotes, batches comprimidos, plugins Java compilados em JAR, PHP CLI real, QuickJS WebAssembly real (incluindo bridges de itens, inventários, players, forms com respostas Promise e cancelamento de scheduler), serialização real do `StartGamePacket` 2259 com propriedades data-driven, round-trip dos packets de forms no codec 2259 e fluxo completo de login → spawn → form → resposta no `core`, Resource Packs com chunks, uma conexão WebRTC NetherNet bidirecional em loopback e uma requisição HTTPS com certificado temporário. Testes de interoperabilidade com o cliente oficial ainda são pendentes.

## Terceiros e licenças

- Cloudburst Protocol e Cloudburst NetherNet: Apache License 2.0; fornecem os serializers e o transporte WebRTC.
- Gson: Apache License 2.0; usado para manifests e protocolo JSON das pontes.
- snappy-java: Apache License 2.0; usado para compressão Snappy raw dos batches Bedrock.
- QuickJS WASM Java: `io.github.stefanrichterhuber:quickjs-wasm-java:1.4.0`, license MIT; executa QuickJS via WebAssembly/Chicory, sem binário nativo ou runtime JavaScript externo.
- PHP CLI: executado como processo externo, não redistribuído no repositório.
- Os schemas JSON da Mojang foram usados somente para verificação de IDs durante o desenvolvimento e não são redistribuídos neste repositório.
