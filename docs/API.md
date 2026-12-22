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

Além da descoberta de manifests, `BehaviorPack.discoverScripts()` lista arquivos `.js` e `ResourcePack.discoverTextures()` lista arquivos `.png`.

## PacketRouter e plugins

`PacketRouter` roteia packets por ID para handlers. `PluginManager` registra plugins e controla enable/disable.

## Packs

`BehaviorPack.discover()` e `ResourcePack.discover()` encontram diretórios com `manifest.json` e expõem o conteúdo bruto do manifest. O parsing completo do JSON e o script runtime ainda estão pendentes.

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

Persistência de worlds em arquivo ainda está pendente.

## Entities

`Entity` mantém identidade, tipo, posição, saúde, metadata e atributos. `EntitySnapshot` permite restauração de estado; `EntityRegistry` gerencia entidades por UUID.

```java
EntityRegistry registry = new EntityRegistry();
Entity entity = new Entity(UUID.randomUUID(), new EntityType("minecraft:zombie"), Vector3.ZERO, 20);
registry.register(entity);
entity.damage(5);
```

Inteligência artificial e persistência em arquivo ainda estão pendentes.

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

Encantamentos ainda estão pendentes.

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

`FormManager` controla o ciclo de envio e submissão. `FormSender` abstrai a entrega ao cliente; a serialização dos pacotes Bedrock ainda não está implementada.

```java
FormManager forms = new FormManager((sender, form, response) -> System.out.println(response));
SimpleForm form = new SimpleForm("Title", "Content", List.of("First", "Second"));
String formId = forms.send(sender, form);
forms.submit(formId, form.respond(0));
```

`CustomForm` aceita `TextInput`, `Dropdown`, `Slider` e `Toggle`, com validação de tipo, índice, faixa e passo.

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

O transporte de sockets e a integração com NetherNet ainda não estão implementados.

## Ciclo de vida

`PowerTodiumServer` expõe `start()`, `stop()`, `getEventBus()`, `getScheduler()`, `getCommandDispatcher()`, `getSessionManager()` e `getSettings()`. Os eventos `Starting`, `Started`, `Stopping` e `Stopped` estão em `ServerEvents`.
