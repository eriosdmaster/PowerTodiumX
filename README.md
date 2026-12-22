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
- Inicializador de mundo/jogador `WorldPlayerInitializer`: registra o player no mundo ativo e produz `StartGamePacket` (protocolo 2259), `SetSpawnPositionPacket` e `SetTimePacket` com seed, dimensão, spawn, clima, tempo e game mode reais, pronto para ser fornecido a `ClientSessionManager` antes de `PLAYER_SPAWN`. A composição automática no bootstrap do `PowerTodiumServer` ainda é um passo separado.
- QuickJS WebAssembly real para Behavior Packs com `@minecraft/server` CommonJS: discovery, dependências, events, scheduler com delay e cancelamento, players, blocos, weather, spawn, entities com health, teleporte e dynamic properties, itens com enchants, inventários, teleporte/game mode e forms `ActionFormData`/`MessageFormData`/`ModalFormData` via `@minecraft/server-ui` com respostas por Promise, sem runtime JavaScript externo e sem binário Node.js.
- Resource Packs com manifests validados, dependências, archives ZIP, SHA-256, chunks e fluxo de respostas do cliente.
- Testes unitários, de serialização, de plugins e de integração de rede/runtime.

Ainda não estão concluídos: a API JavaScript oficial completa (o subconjunto implementado é documentado em `docs/API.md`), um certificado TLS de produção emitido por CA, um teste de interoperabilidade com o cliente oficial e a composição automática do inicializador de mundo no bootstrap do servidor. Os forms do JavaScript são publicados como eventos `form.send` para um adaptador de transporte; a entrega direta via `FormPacket` de rede ainda não está implementada. O `StartGamePacket` usa as propriedades de bloco dos blocos registrados/carregados, não um registro vanilla completo e data-driven. O login e o fluxo de sessão implementados não devem ser interpretados como certificação de compatibilidade completa com o cliente oficial; a cobertura do registro de pacotes também não é essa certificação.

## Requisitos

- JDK 25.
- Gradle wrapper incluído no repositório; não é necessário instalar Gradle globalmente.
- PHP CLI para o runtime e os testes PHP. O executável é `php` por padrão; defina `PHP_BINARY` ou a propriedade `powertodiumx.php.binary` para usar outro caminho.

## Compilação e testes

```bash
./gradlew test
./gradlew build
```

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
