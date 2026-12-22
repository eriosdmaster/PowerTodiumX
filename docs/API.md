# APIs implementadas

## EventBus

Registra listeners por tipo de evento e prioridade. Listeners `MONITOR` ainda são chamados após cancelamento; os demais são ignorados.

```java
EventBus events = new EventBus();
AutoCloseable registration = events.register(MyEvent.class, EventPriority.NORMAL, event -> System.out.println(event));
events.publish(new MyEvent());
registration.close();
```

Exceções de listeners são registradas com `System.Logger` e não interrompem os listeners seguintes.

## ServerScheduler

Tarefas síncronas ficam na fila até `runPendingSyncTasks()`. Tarefas assíncronas usam um executor de thread única agendado.

```java
try (ServerScheduler scheduler = new ServerScheduler("example-async")) {
    SyncTask sync = scheduler.scheduleSync(() -> System.out.println("tick"));
    AsyncTask async = scheduler.scheduleAsync(() -> System.out.println("async"), Duration.ofSeconds(1));
    scheduler.runPendingSyncTasks();
}
```

## Permissões

`PermissionManager` resolve permissões diretas, curingas e herança entre grupos. Grupos desconhecidos e ciclos são rejeitados.

```java
PermissionManager permissions = new PermissionManager();
permissions.register(new PermissionGroup("base", Set.of("world.edit")));
permissions.register(new PermissionGroup("builder", "base", Set.of("world.spawn")));
PermissionSubject subject = permissions.subject(Set.of("builder"), Set.of());
```

## Comandos

`CommandDispatcher` registra nomes e aliases, verifica permissões e envia erros ao `CommandSender`.

```java
CommandDispatcher dispatcher = new CommandDispatcher();
dispatcher.register(new HelpCommand(dispatcher));
dispatcher.dispatch(sender, "help");
```

## WorldStorage

`FileWorldStorage` salva e carrega worlds em arquivo binário, preservando settings, tempo, clima, spawn, border, chunks carregados e blocos. Nomes de worlds não podem conter separadores de caminho.

## Pack Discovery

Além da descoberta de manifests, `BehaviorPack.discoverScripts()` lista arquivos `.js` e `ResourcePack.discoverTextures()` lista arquivos `.png`. `JavaScriptPackManager` carrega os entries de script e ordena dependências conhecidas.

## PacketRouter e plugins

`PacketRouter` roteia packets por ID para handlers. `PluginManager` registra plugins e controla enable/disable.

## Packs

`BehaviorPack.discover()` e `ResourcePack.discover()` encontram diretórios com `manifest.json` e expõem o conteúdo bruto do manifest. O `JavaScriptPackManager` faz o parsing dos modules de script e carrega os entries.

## Resource Pack distribution

`ResourcePackManager` valida `header.uuid`, versão tripla e module `resources`, ordena dependências internas e gera archives ZIP determinísticos com SHA-256. O fluxo por jogador implementa `ResourcePacksInfoPacket`, `ResourcePackDataInfoPacket`, `ResourcePackChunkDataPacket`, `ResourcePackStackPacket` e respostas `SEND_PACKS`, `HAVE_ALL_PACKS` e `COMPLETED`.

`ResourcePackSender` conecta o manager a um transporte. O sender é síncrono: chunks são liberados após `send`; implementações assíncronas devem reter ou copiar o buffer. No modo Cloudburst do NetherNet, o pipeline codifica batches e compressão e `ClientSessionManager` integra o fluxo de resource packs ao login. `ResourcePackManager.close(playerId)` libera o estado por jogador no disconnect. Os testes abrem conexões reais em loopback nos dois sentidos.

## PacketBuffer

`PacketWriter` e `PacketReader` codificam tipos primitivos big-endian: byte, short, int, long, float, double, boolean e bytes. Não representa o layout completo dos packets Bedrock.

## PatrolAI e repair

`PatrolAI` percorre waypoints em ordem. `ItemStack.repair()` reduz o dano preservando count e encantamentos.

## Players

`Player` mantém identidade, nome, GameMode, posição e inventário. `PlayerRegistry` gerencia players por UUID.

```java
PlayerRegistry registry = new PlayerRegistry();
Player player = new Player(UUID.randomUUID(), "Alex", GameMode.SURVIVAL, Vector3.ZERO, new Inventory(36));
registry.register(player);
```

## Enchantments

`ItemStack` aceita encantamentos por ID e nível. `EnchantmentRegistry` gerencia os tipos de encantamento.

```java
ItemStack stack = new ItemStack(item).withEnchantment("sharpness", 2);
```

## Entity AI

`EntityAI` representa comportamento por tick. `MoveTowardsTargetAI` move a entidade na direção do alvo sem overshoot.

## Worlds

`World` gerencia chunks, blocos, tempo, clima, spawn e border. `WorldManager` controla múltiplos worlds e teletransporte entre eles. `FlatChunkGenerator` gera camadas planas.

```java
WorldManager manager = new WorldManager();
World world = new World("world", new WorldSettings(1, Dimension.OVERWORLD, true),
        new BlockPos(0, 64, 0), new WorldBorder(-100, 100, -100, 100));
manager.createWorld(world);
world.loadChunk(new ChunkPos(0, 0), new FlatChunkGenerator());
```

`FileWorldStorage` implementa persistência binária com saves atômicos e validação de caminhos.

## Entities

`Entity` mantém identidade, tipo, posição, saúde, metadata e atributos. `EntitySnapshot` permite restauração de estado; `EntityRegistry` gerencia entidades por UUID.

```java
EntityRegistry registry = new EntityRegistry();
Entity entity = new Entity(UUID.randomUUID(), new EntityType("minecraft:zombie"), Vector3.ZERO, 20);
registry.register(entity);
entity.damage(5);
```

IA básica está implementada; IA avançada e persistência de entidades em arquivo ainda estão pendentes.

## Inventory

`Inventory` gerencia slots de `ItemStack`. `addItem()` faz merge com stacks compatíveis e retorna o leftover quando não há espaço.

```java
Inventory inventory = new Inventory(36);
ItemStack stack = new ItemStack(new Item("minecraft:stone"), 64);
Optional<ItemStack> leftover = inventory.addItem(stack);
```

As regras específicas de survival e creative ainda estão pendentes.

## Items

`Item` define limites de stack e durabilidade. `ItemStack` valida quantidade e dano, e `ItemRegistry` gerencia os itens por ID.

```java
ItemRegistry registry = new ItemRegistry();
Item pickaxe = new Item("minecraft:pickaxe", 1, 100, Map.of());
registry.register(pickaxe);
ItemStack stack = new ItemStack(pickaxe).withDamage(25);
```

Encantamentos no `ItemStack` e no registro estão implementados; mapeamento completo para packets ainda está pendente.

## Blocks

`Block` é imutável e permite criar novas versões com estados e propriedades. `BlockRegistry` registra, consulta e remove blocos por ID.

```java
BlockRegistry registry = new BlockRegistry();
Block block = new Block("custom:block").withState("facing", "north");
registry.register(block);
```

`World.breakBlock()` remove e retorna o bloco anterior; `World.placeBlock()` coloca apenas em posição vazia.

## Storage

`KeyValueStore` expõe operações de strings. `InMemoryKeyValueStore` mantém os dados em memória; `FileKeyValueStore` carrega e persiste em arquivo, usando substituição atômica quando suportada.

```java
KeyValueStore memory = new InMemoryKeyValueStore();
memory.put("motd", "Hello");
KeyValueStore file = new FileKeyValueStore(Path.of("data/store.properties"));
file.put("motd", "Hello");
```

Falhas de persistência são propagadas como `UncheckedIOException` e a alteração em memória é revertida.

## Scoreboards

`Scoreboard` registra objetivos e gerencia scores por holder. `getScores()` ordena conforme `ScoreboardSortOrder`, com desempate pelo nome do holder.

```java
Scoreboard scoreboard = new Scoreboard();
scoreboard.registerObjective(new ScoreboardObjective("kills", "Kills", ScoreboardCriteria.PLAYER_KILL, ScoreboardSortOrder.DESCENDING));
scoreboard.setScore("Alice", "kills", 1);
List<ScoreEntry> leaders = scoreboard.getScores("kills");
```

Os critérios disponíveis estão em `ScoreboardCriteria`. Mapeamentos de pacotes Bedrock ainda estão pendentes.

## Formulários

`FormManager` controla o ciclo de envio e submissão. `FormSender` abstrai a entrega ao cliente e `FormSenderProvider` cria senders por player. `FormJson` serializa os forms no schema JSON do cliente Bedrock (`form`, `modal` e `custom_form` com `input`/`dropdown`/`slider`/`toggle`) e converte as respostas `ModalFormResponsePacket.formData` de volta para `FormResponse` tipada; resposta nula/fechada produz o estado `close()` ou os defaults do custom form.

```java
FormManager forms = new FormManager((sender, form, response) -> System.out.println(response));
SimpleForm form = new SimpleForm("Title", "Content", List.of("First", "Second"));
String formId = forms.send(sender, form);
forms.submit(formId, form.respond(0));
```

`CustomForm` aceita `TextInput`, `Dropdown`, `Slider` e `Toggle`, com validação de tipo, índice, faixa e passo. `FormManager.getForm(formId)` expõe o form pendente e `setCallback` permite compartilhar um único manager entre o servidor e o runtime JavaScript.

## Forms sobre a rede Bedrock

`NetworkFormSender` implementa `FormSender` e envia `ModalFormRequestPacket` (formId numérico + JSON) pela `ClientSessionManager`. `NetworkFormBridge` resolve o sender de um player UUID e recebe as respostas: `ClientSessionManager` roteia `ModalFormResponsePacket` recebidos no estado `SPAWNED` para `bridge.handle`, que valida e submete no `FormManager`. O `PowerTodiumServer.createClientSessionManager` monta esse bridge automaticamente e publica `ServerEvents.FormSubmitted` quando a resposta é validada; `server.sendForm(playerId, form)` envia um form a um player conectado. Sem esse manager montado, o bridge JavaScript continua publicando o evento `form.send`.

## Configuração

`ConfigurationLoader` carrega `server.properties` e retorna defaults para valores ausentes. `ServerSettings` valida endereço, porta e número máximo de jogadores.

```java
ServerSettings settings = ConfigurationLoader.loadOrDefault(Path.of("server.properties"));
PowerTodiumServer server = new PowerTodiumServer(settings);
```

Chaves suportadas: `bind.address`, `server.port`, `server.max-players` e `server.motd`.

## Sessões de rede

`SessionManager` registra e remove sessões. `Session` só permite transições válidas entre os estados de conexão e é encerrada pelo servidor durante `stop()`.

```java
SessionManager sessions = new SessionManager();
Session session = sessions.open(remoteAddress);
session.transitionTo(ConnectionState.CONNECTED);
sessions.remove(session.getId());
```

`NetherNetTransport` implementa signaling HTTP/HTTPS, data channels WebRTC, sessions e roteamento de packets Bedrock. O construtor original mantém o modo raw; o construtor com `ClientSessionManager` ativa o pipeline Cloudburst v3, batches, compressão e o fluxo `RequestNetworkSettingsPacket` → `NetworkSettingsPacket` → `LoginPacket` → resource packs → inicialização. `LoginAuthenticator` valida chains JWT e client data, delega tokens Mojang e permite offline somente quando configurado explicitamente. O adaptador NetherNet verifica o binding da chave e, quando presente, o XUID do transporte. Os testes usam somente loopback e identidades com chaves fixadas.

## Inicialização de mundo/jogador

`WorldPlayerInitializer` implementa `PlayerInitializer` e é o componente que deve ser entregue ao `ClientSessionManager` para que o fluxo de login produza um spawn real. Ele exige um mundo ativo, registra um player survival no spawn do mundo quando a identidade ainda não existe e retorna exatamente três packets na ordem: `StartGamePacket`, `SetSpawnPositionPacket` e `SetTimePacket`.

```java
WorldPlayerInitializer initializer = new WorldPlayerInitializer(worlds, players, blocks);
ClientSessionManager sessions = new ClientSessionManager(networkSessions, authenticator, resourcePacks, initializer);
```

No bootstrap do servidor a composição é automática: `PowerTodiumServer.start()` cria o mundo padrão `world` com o chunk do spawn gerado por `FlatChunkGenerator`, e `createClientSessionManager(authenticator, resourcePacks)` usa o `SessionManager`, o `WorldPlayerInitializer` e o `FormManager` do próprio servidor.

O `StartGamePacket` usa a seed, dimensão, spawn, clima, tempo e game mode/posição reais do mundo e do player. IDs de dimensão: overworld `0`, nether `1`, the end `2`; o ciclo de lua usa `192_000` ticks. Os unique entity IDs são determinísticos a partir do UUID do player e o runtime ID usa uma sequência `AtomicLong`. Para o protocolo 2259 o serializer Cloudburst (`StartGameSerializer_v419`) grava `blockProperties`, não o antigo `blockPalette`: o initializer preenche essa lista com as propriedades não vazias do `BlockPropertyRegistry` (dataset data-driven JSON), dos blocos registrados e dos blocos dos chunks carregados; blocos registrados sobrescrevem entradas do dataset e blocos de chunks não sobrescrevem os registrados. Booleanos são gravados como byte no NBT.

`BlockPropertyRegistry.load(path)`, `load(inputStream)` e `loadDefault()` leem o dataset de `/powertodiumx/block_properties.json` no classpath. O dataset vanilla completo da Mojang não é redistribuído (EULA da Mojang e dataset LGPL no Cloudburst Server): para ter a lista vanilla completa, o operador fornece o arquivo próprio com licença adequada. Sem dataset, a lista vem apenas dos blocos registrados e dos chunks carregados.

Os testes serializam os packets reais e verificam também a reutilização do estado de um player existente, a recusa de inicialização sem mundo ativo e a inclusão de propriedades data-driven no `StartGamePacket` serializado.

## Ciclo de vida

`PowerTodiumServer` expõe `start()`, `stop()`, `getEventBus()`, `getScheduler()`, `getCommandDispatcher()`, `getSessionManager()` e `getSettings()`. Os eventos `Starting`, `Started`, `Stopping` e `Stopped` estão em `ServerEvents`. `setNetherNetTransport`, `setPluginLoader`, `setPhpPluginManager` e `setJavaScriptPackManager` configuram integrações opcionais antes do startup; nenhum listener ou runtime externo é iniciado por padrão. O servidor também expõe `getWorldManager()`, `getPlayerRegistry()`, `getBlockRegistry()`, `getFormManager()` e `getPlayerInitializer()`; `createClientSessionManager` monta a sessão de login com o initializer e o bridge de forms, e `sendForm`/`formSender` entregam forms a players conectados. Quando o `JavaScriptPackManager` está configurado, ele compartilha o `FormManager` do servidor e usa o sender de rede como provider de forms.

## Protocolo Bedrock 2259

`BedrockProtocol2259` expõe o codec Cloudburst v2259, definições de packets, IDs suportados e métodos `encode`/`decode`. `BedrockPacketCodec` implementa o frame v3 com ID de 10 bits e sub-clients de 2 bits, rejeita bytes excedentes e libera buffers reference-counted.

```java
BedrockProtocol2259 protocol = new BedrockProtocol2259();
RequestNetworkSettingsPacket packet = new RequestNetworkSettingsPacket();
packet.setProtocolVersion(2259);
byte[] encoded = protocol.encode(packet);
```

O teste de cobertura lê os 244 IDs oficiais e verifica factory e serializer de cada um. `BedrockBatchCodec` implementa frames `0xff` (sem compresão), `0x00` (raw-ZLIB) e `0x01` (Snappy raw), com limite de 10 MiB para descompressão. O Snappy usa `snappy-java`; a criptografia completa da sessão Bedrock ainda não é uma implementação completa.

## NetherNet

`NetherNetSettings` configura bind address, `OperatorIdentity`, `TokenTrust`, `PongData`, HTTP e TLS. Use `create(address, identity, sslContext)`, `create(address, identity, certificateChain, privateKey)` ou `create(address, identity, pkcs12Path, password)` para configurar TLS; `withSslContext` também está disponível. Senhas não são armazenadas no settings. Se `requiresTls` estiver ativo sem contexto, `NetherNetTransport.start()` falha antes de abrir o listener, em vez de iniciar em plaintext. `NetherNetTransport` gera o signaling Cloudburst, abre o servidor Netty, cria sessions e entrega packets ao `BedrockPacketHandler`.

Os testes abrem data channels WebRTC reais entre cliente e servidor em `127.0.0.1`, fixam as chaves públicas das identidades e exercitam NetworkSettings, login e resource packs até `ResourcePackStackPacket`; o modo raw também é testado nos dois sentidos. Não foi realizado um teste com o cliente oficial do Minecraft nem validação de produção dos tokens Mojang.

## Plugin loader Java

O loader descobre subdiretórios imediatos de `plugins/` que contenham `plugin.json`:

```json
{
  "name": "example",
  "version": "1.0.0",
  "main": "example.ExamplePlugin",
  "api": "1.0",
  "depends": [],
  "jar": "example.jar"
}
```

Se `jar` for omitido, deve existir exatamente um JAR no diretório. O loader valida a classe principal contra `Plugin`, ordena dependências, detecta ciclos/ausências, isola cada JAR em um `URLClassLoader` e executa rollback de registro, enable e classloader em falhas.

```java
PluginManager plugins = new PluginManager();
try (PluginLoader loader = new PluginLoader(Path.of("plugins"), plugins)) {
    loader.loadAll();
}
```

## PHP runtime

O runtime executa um PHP CLI real. Por padrão usa `php`; `PHP_BINARY` ou `powertodiumx.php.binary` selecionam outro executável. O processo persistente troca mensagens JSON com timeout e suporta chamadas Java -> PHP e PHP -> Java.

Um plugin PHP usa o namespace `todium` e retorna um objeto `PluginBase` do arquivo principal:

```php
<?php
return new class extends \todium\PluginBase {
    public function onEnable(): void {
        $this->getServer()->registerCommand('hello', function ($sender, $arguments) {
            return 'Hello ' . $arguments;
        });
    }
};
```

O manifest PHP tem `name`, `version`, `api` e `main`; `depends` e `class` são opcionais. O bridge implementa logger, players, worlds, storage, comandos, eventos, tarefas agendadas e scoreboards. Forms, resource packs e a API JavaScript completa ainda não estão expostas pelo bridge PHP.

A API de scoreboard do PHP expõe `registerScoreboardObjective()`, `unregisterScoreboardObjective()`, `getScoreboardObjectives()`, `setScore()`, `getScore()`, `removeScore()`, `clearScores()` e `getScores()`. Objetivos são registrados em nome do plugin e removidos automaticamente no unload; um plugin não pode remover um objetivo pertencente a outro.

## JavaScript e Behavior Packs

`JavaScriptRuntime` executa QuickJS real compilado para WebAssembly, com limites de tempo e memória e ponte síncrona bidirecional Java ↔ JavaScript. Não requer runtime JavaScript externo. `JavaScriptPackManager` descobre Behavior Packs, lê o module `script`, valida o entry e ordena dependências internas conhecidas; dependências externas são mantidas como metadados.

O bridge CommonJS `@minecraft/server` implementa snapshots de `world.getPlayers()`, `world.getAllPlayers()` e `world.getPlayer()`, `world.getDimension()`, `dimension.getBlock()`, `dimension.setBlock()`, `dimension.breakBlock()`, `dimension.getTime()`, `dimension.setTime()`, `dimension.getWeather()`, `dimension.setWeather()`, `dimension.getSpawn()`, `dimension.setSpawn()`, `world.getEntities()`, `world.getEntity()`, eventos `world.afterEvents`/`system.afterEvents` e `system.run(callback, delayTicks?)`. Entities expõem `typeId`, `location`, `health`, `maxHealth`, `teleport`, `damage`, `heal`, `remove`, `getDynamicProperty` e `setDynamicProperty`; properties usam JSON nos metadados e `null` remove a chave. Players expõem `teleport`, `gameMode`, `getComponent('minecraft:inventory')` e `showForm`. `ItemStack` suporta `amount`, `typeId`, `enchantments` e `getEnchantmentLevel`. O component de inventário implementa `size`, `getItem`, `setItem`, `addItem`, `removeItem` e `clear`; `addItem` preserva encantamentos no merge e no leftover. `system.clearRun(id)` cancela tarefas agendadas. Scripts usam `require('@minecraft/server')`.

`require('@minecraft/server-ui')` expõe `ActionFormData`, `MessageFormData` e `ModalFormData` (com `textField`, `dropdown`, `slider` e `toggle`). `player.showForm(form)` retorna uma Promise resolvida quando `FormManager.submit` é chamado com a resposta tipada: índice para action form, booleano para message form e array de valores para modal form. Por padrão o envio é publicado como evento `form.send` no EventBus com `formId`, `player` e a definição do form. Quando o servidor monta `createClientSessionManager` com o `JavaScriptPackManager` configurado, o manager e o provider de forms são compartilhados e o envio usa `ModalFormRequestPacket` de rede, com a resposta do cliente resolvendo a Promise.

O loader CommonJS suportado implementa `require('@minecraft/server')` e `require('@minecraft/server-ui')` e encapsula cada entry com `module` e `exports`; outros módulos e ES modules não são carregados. Scoreboards, custom components, events before, sincronização de players e a API oficial completa ainda não são implementações completas. Entities ficam no registry global do servidor, não são filtradas por dimensão. O runtime não deve ser descrito como compatibilidade total com `@minecraft/server` nem com `@minecraft/server-ui`.

## Limitações explícitas

- Sincronização completa de gameplay após o login (chunks, entidades, inventários e movimento em rede ainda não são transmitidos).
- Dataset vanilla completo de block properties não redistribuído por licença: sem arquivo fornecido pelo operador, o `StartGamePacket` lista apenas blocos registrados e de chunks carregados.
- Sem `createClientSessionManager` montado, forms do JavaScript ficam restritos ao evento `form.send` para adaptadores de transporte.
- Validação de produção dos tokens Mojang e teste de interoperabilidade com o cliente oficial.
- Criptografia completa da sessão Bedrock e certificado TLS de produção emitido por CA.
- Testes de carga de rede.
- APIs PHP ainda não implementadas para forms/resource packs; a API JavaScript está limitada ao subconjunto CommonJS documentado acima e não expõe scoreboards ou packs.
