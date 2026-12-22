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
- Testes unitários dos subsistemas implementados.

O transporte de rede, o protocolo Bedrock completo, o plugin loader e os runtimes PHP/JavaScript ainda estão pendentes; o gerenciamento de sessões e o ciclo de vida básico de plugins já estão disponíveis.

## Requisitos

- JDK 25.
- Gradle wrapper incluído no repositório; não é necessário instalar Gradle globalmente.

## Compilação e testes

```bash
./gradlew test
./gradlew build
```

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
