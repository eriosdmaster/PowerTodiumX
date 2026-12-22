# PowerTodiumX

PowerTodiumX é um servidor Minecraft Bedrock independente, desenvolvido em Java 25 com Gradle 9.2.1.

## Estado atual

Esta etapa estabelece a base executável do projeto:

- Estrutura Gradle multimódulo com todos os módulos planejados.
- Ciclo de vida do servidor com eventos de inicialização e encerramento.
- Barramento de eventos com prioridades, cancelamento e registro removível.
- Scheduler com tarefas síncronas e assíncronas.
- Comandos, aliases, permissões e herança de grupos.
- Console interativo com comandos `help`, `version` e `stop`.
- Gerenciador de sessões de rede com transições de estado e encerramento no lifecycle.
- Configuração tipada do servidor com defaults, carga de `server.properties` e validação.
- Formulários SimpleForm, ModalForm e CustomForm com respostas tipadas, validação e callbacks.
- Scoreboards com objetivos, critérios, scores e ordenação.
- Storage key-value em memória e em arquivo com persistência atômica.
- Registro de blocos com estados e propriedades imutáveis.
- Registro de itens com stacks, componentes e durabilidade.
- Inventários com slots, adição, merge e remoção de items.
- Entidades com ciclo de vida, saúde, movimento, metadata, atributos e snapshots.
- Worlds com chunks, dimensões, tempo, clima, spawn e geração planar.
- Player session com GameMode e PlayerRegistry.
- Block break/place, item enchantments e entity AI básico.
- Behavior/Resource Pack discovery, PacketBuffer, PatrolAI e item repair.
- World persistence, pack script/texture discovery, PacketRouter e plugin lifecycle.
- Protocolo Bedrock 2259 com frame v3, codecs de pacotes e batches raw-ZLIB/Snappy. O registro cobre os 244 IDs oficiais verificados; os serializers são fornecidos pela biblioteca Apache-2.0 Cloudburst Protocol.
- NetherNet com signaling HTTP/HTTPS, sessions, roteamento de pacotes, data channels WebRTC e configuração TLS por contexto Netty, PKCS12 ou PEM. O pipeline Cloudburst implementa batches, compressão e login/sessão com binding da identidade do transporte. Os testes abrem conexões reais somente em `127.0.0.1`.
- Plugin loader Java com manifests, dependências topológicas, classloaders изолados, unload e rollback de falhas.
- PHP CLI real com processo persistente, ponte JSON bidirecional e namespace `todium`: plugins, comandos, eventos, scheduler, storage, players, worlds e scoreboards.
- Inicializador de mundo/jogador `WorldPlayerInitializer` composto no bootstrap do `PowerTodiumServer`: o servidor cria o mundo padrão `world` (chunk do spawn gerado por `FlatChunkGenerator`), expõe `WorldManager`/`PlayerRegistry`/`BlockRegistry` e monta `ClientSessionManager` via `createClientSessionManager`, que envia `StartGamePacket` (protocolo 2259), `SetSpawnPositionPacket` e `SetTimePacket` antes de `PLAYER_SPAWN`.
- Forms Bedrock de rede: `NetworkFormSender` envia `ModalFormRequestPacket` com JSON no schema do cliente e `ClientSessionManager` roteia `ModalFormResponsePacket` de volta ao `FormManager` (`NetworkFormBridge`), com respostas validadas e evento `ServerEvents.FormSubmitted`. Plugins Java e Behavior Packs JavaScript compartilham o mesmo `FormManager` do servidor.
- `BlockPropertyRegistry` data-driven: dataset JSON de propriedades de bloco carregado de arquivo, stream ou resource de classe (`/powertodiumx/block_properties.json`), mesclado às propriedades dos blocos registrados e dos chunks carregados no `StartGamePacket`. O dataset vanilla completo da Mojang não é redistribuído (EULA/LGPL); o operador fornece o arquivo com sua licença.
- QuickJS WebAssembly real para Behavior Packs com `@minecraft/server` CommonJS: discovery, dependências, events, scheduler com delay e cancelamento, players, blocos, weather, spawn, entities com health, teleporte e dynamic properties, itens com enchants, inventários, teleporte/game mode e forms `ActionFormData`/`MessageFormData`/`ModalFormData` via `@minecraft/server-ui` com respostas por Promise, sem runtime JavaScript externo e sem binário Node.js.
- Resource Packs com manifests validados, dependências, archives ZIP, SHA-256, chunks e fluxo de respostas do cliente.
- Testes unitários, de serialização, de plugins e de integração de rede/runtime.

Ainda não estão concluídos: a API JavaScript oficial completa (o subconjunto implementado é documentado em `docs/API.md`), um certificado TLS de produção emitido por CA e um teste de interoperabilidade com o cliente oficial. Sem um `ClientSessionManager` montado pelo servidor, os forms do JavaScript são publicados como eventos `form.send` para um adaptador de transporte; com `createClientSessionManager`, a entrega usa `ModalFormRequestPacket`/`ModalFormResponsePacket` de rede. O dataset vanilla completo de block properties não é redistribuído por licença; sem ele, o `StartGamePacket` lista as propriedades dos blocos registrados, dos chunks carregados e do dataset fornecido pelo operador. O login e o fluxo de sessão implementados não devem ser interpretados como certificação de compatibilidade completa com o cliente oficial; a cobertura do registro de pacotes também não é essa certificação.

## Requisitos

- JDK 25.
- Gradle wrapper incluído no repositório; não é necessário instalar Gradle globalmente.
- PHP CLI para o runtime e os testes PHP. O executável é `php` por padrão; defina `PHP_BINARY` ou a propriedade `powertodiumx.php.binary` para usar outro caminho.

## Compilação e testes

```bash
./gradlew test
./gradlew build
```

A distribuição completa do servidor, com o JAR da aplicação e as libs separadas, é gerada com:

```bash
./gradlew :server:distZip
```

O ZIP fica em `server/build/distributions/server-0.1.0-SNAPSHOT.zip`, com o script `bin/server` e as
dependências em `lib/`. O workflow **Server distribution** (`.github/workflows/jar.yml`) compila essa
distribuição, faz um smoke test iniciando e encerrando o servidor e publica o artifact
`powertodiumx-server-dist` em pull requests, pushes em `main`, tags `v*` e via `workflow_dispatch`.

Os testes PHP e JavaScript são execução real, não são ignorados quando os runtimes estão ausentes. O JavaScript usa QuickJS compilado para WebAssembly; no CI, o workflow instala apenas o PHP CLI adicional antes do build.

## Console

```bash
./gradlew :server:run
```

Comandos disponíveis no console:

- `help`: lista os comandos registrados.
- `version`: mostra nome e versão do servidor.
- `stop`: encerra o servidor.

## Configuração

Copie `server.properties.example` para `server.properties` e ajuste os valores desejados. Se o arquivo não existir, o servidor usa os defaults.

## Documentação

- [Arquitetura e módulos](docs/ARCHITECTURE.md)
- [APIs implementadas](docs/API.md)
- [Terceiros e licenças](docs/THIRD_PARTY.md)
