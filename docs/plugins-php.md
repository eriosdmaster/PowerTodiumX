# PHP plugins — PocketMine-style API

PowerTodiumX loads PHP plugins from folders in `plugins/`. Each plugin has a `plugin.yml` manifest and PHP source under `src/`. The public PHP namespace intentionally follows PocketMine conventions (`pocketmine\plugin\PluginBase`, `pocketmine\event\Listener`, `pocketmine\player\Player`, `pocketmine\command\Command`).

## Requirements

- PHP CLI 8.2 or newer available as `php` on PATH.
- Java 25 and the normal PowerTodiumX runtime requirements.
- PHP plugins are trusted server-side code. They execute in a separate PHP process, but this is **not** an OS sandbox. Only install plugins whose source you trust.

Override the PHP executable with `-Dpowertodium.php=/path/to/php`.

## Custom items and blocks

Register definitions during `onEnable()`. Identifiers must be namespaced (`namespace:name`), duplicate identifiers are rejected, item stack size must be 1–64 and durability must be non-negative.

```php
use pocketmine\item\CustomItemRegistry;
use pocketmine\block\CustomBlockRegistry;

CustomItemRegistry::register(
    "demo:power_gem",
    "Power Gem",
    16,
    0,
    [
        "minecraft:display_name" => ["value" => "Power Gem"],
        "minecraft:icon" => ["textures" => ["default" => "power_gem"]]
    ]
);

CustomBlockRegistry::register(
    "demo:glowing_block",
    "Glowing Block",
    2.0,
    6.0,
    true,
    false,
    ["demo:active" => true]
);
```

- `CustomItemRegistry::register(identifier, displayName, maxStackSize=64, maxDamage=0, components=[])`
- `CustomItemRegistry::count()`
- `CustomBlockRegistry::register(identifier, displayName, hardness=1.0, resistance=1.0, solid=true, transparent=false, states=[])`
- `CustomBlockRegistry::count()`

The server assigns custom item runtime IDs after the extracted vanilla item palette. Custom items are added to the item component registry and creative content packet. Custom block states are appended to StartGame's block palette and to the chunk palette; the `solid` property is used by server collision checks. Resource and behavior pack archives are transferred to clients through the Bedrock pack negotiation/chunk protocol or the optional HTTP CDN. However, the server does not synthesize client-side item/block JSON, textures, atlases, geometry or models. Complete typed component conversion, block breaking/drops and all vanilla component semantics remain in progress. A definition being registered server-side does not by itself create a client-side texture or model.

## Behavior packs and functions

Pass a folder containing behavior-pack subfolders:

```sh
gradle :server:run --args="--data-dir=gamedata --behavior-packs=examples/behavior_packs"
```

The first runtime stage loads `manifest.json`, custom definitions under `items/` and `blocks/`, and `.mcfunction` files under `functions/`. Function names use the lowercased pack-folder name as namespace. For the sample pack, run this in the server console:

```text
function powertodiumdemo:welcome
function powertodiumdemo:give_gem
```

Supported commands inside functions in this stage:

- `say <message>` — broadcast to online players.
- `give <player> <item> [count]` — add an item to the player's inventory.
- `setblock <x> <y> <z> <namespace:block>` — set and broadcast a block update.
- `tp <player> <x> <y> <z>` — teleport an online player.
- `function <namespace:path>` — call another function.
- `me <action>` — broadcast an emote.
- `list` — broadcast the online player list.
- `kill <player|@a>` — kill one online player or all online players.
- `summon <entity> <x> <y> <z>` — spawn a registered Behavior Pack entity.

Function execution has recursion-depth and command-count limits. Unknown commands fail instead of being silently ignored. This is still a partial command implementation: it does not yet implement the complete vanilla command tree, Brigadier argument types/selectors, permissions/command feedback parity, or all command side effects. It is not full Minecraft command or Molang support.

## Folder layout

```text
plugins/
└── HelloWorld/
    ├── plugin.yml
    └── src/
        └── Main.php
plugin_data/
└── HelloWorld/
```

## plugin.yml

```yaml
name: HelloWorld
main: example\helloworld\Main
version: 1.0.0
api: 5.0.0
load: POSTWORLD
commands:
  hello:
    description: Sends a greeting
    usage: "/hello"
    permission: helloworld.command
permissions:
  helloworld.command:
    default: true
```

## Example plugin

```php
<?php
declare(strict_types=1);

namespace example\helloworld;

use pocketmine\command\Command;
use pocketmine\command\CommandSender;
use pocketmine\event\Listener;
use pocketmine\event\player\PlayerJoinEvent;
use pocketmine\plugin\PluginBase;

final class Main extends PluginBase implements Listener{
    protected function onEnable() : void{
        $this->getLogger()->info("HelloWorld enabled");
        $this->getServer()->getPluginManager()->registerEvents($this, $this);
    }

    public function onJoin(PlayerJoinEvent $event) : void{
        $event->getPlayer()->sendMessage("Welcome to PowerTodiumX!");
    }

    public function onCommand(CommandSender $sender, Command $command, string $label, array $args) : bool{
        if(strtolower($command->getName()) !== "hello"){
            return false;
        }
        $sender->sendMessage("Hello from a PHP plugin!");
        return true;
    }
}
```

## Implemented API surface

- `PluginBase`: lifecycle hooks, `onCommand`, `getServer`, `getName`, `getDescription`, `getDataFolder`, `getLogger`, `getScheduler`.
- `PluginManager`: `registerEvents()`, `getPlugin()`, `getPlugins()`.
- Events: `Event`, `CancellableEvent`, player join/quit/chat, entity spawn/damage and server start/stop.
- Commands: `Command`, `CommandSender`, manifest command registration and `onCommand()`.
- Players: name/XUID/UUID, message delivery, permissions, teleport, kick and inventory operations currently wired to the live session.
- Scheduler: immediate-next-tick, delayed and repeating tasks, cancellation.
- Custom item/block definition registration through the APIs above.
- Bedrock SimpleForm, ModalForm and CustomForm builders, `Player::sendForm()` and `PlayerFormRespondedEvent`.
- Scoreboard sidebar API with stable fake-player identities, line/objective removal and per-viewer display.
- Experimental protocol-2259 DDUI screen opening, typed DataStore updates and client update/close events.
- `pocketmine\\resourcepacks\\ResourcePackAPI` to reload pack archives and inspect the loaded pack list.
- Logging, per-plugin data directories, server-side behavior function command dispatch and generic decoded serverbound packet event.

## Bedrock protocol receive event

Plugins may subscribe to `powertodium\\event\\protocol\\BedrockPacketReceiveEvent`. It provides protocol number, game version, packet ID/class, direction and authenticated player metadata. The event is cancellable and runs before the built-in packet dispatcher. It exposes packet metadata rather than arbitrary Java objects to the PHP process.

## Compatibility boundary

This is a PocketMine-shaped compatibility subset, not the PocketMine-MP implementation and not a drop-in replacement for arbitrary PMMP 5 plugins. Full player/world APIs, all event sources, permission attachments, YAML Config, PHAR loading, async tasks, complete block/item semantics, per-world pack stacks and full Behavior Pack script/Molang execution remain incomplete. DDUI is experimental and has not yet been validated against a real Bedrock 1.26.70 client.


## Entity API

The PHP runtime exposes the live entity registry through `pocketmine\\entity\\EntityAPI`:

```php
use pocketmine\\entity\\EntityAPI;

$id = EntityAPI::spawn("minecraft:zombie", 100, 64, 100);
$entity = $id !== null ? EntityAPI::get($id) : null;
$nearbyTypeCount = EntityAPI::count("minecraft:zombie");
$allEntities = EntityAPI::getAll();
$zombies = EntityAPI::getAll("minecraft:zombie");
if($id !== null){
    EntityAPI::damage($id, 5.0);
    // EntityAPI::remove($id) removes the live actor from the world.
}
```

Entity snapshots include UUID, identifier, position, health, maxHealth, scale and alive state. `getAll()` returns a snapshot, not mutable Java-backed objects. Entity definitions, component groups, events, spawn rules and AI are loaded from Behavior Pack JSON; only components with runtime handlers are simulated. Removing an entity despawns it and emits the server-side removal/death notification.


## Behavior Pack runtime extensions (initial implementation)

The server now indexes additional Behavior Pack data resources at load time:

- `loot_tables/*.json`: weighted item entries, pool rolls, bonus rolls and `set_count` item functions. Entity definitions that declare `minecraft:loot` now roll their referenced table on death and dispatch `pocketmine\\event\\entity\\EntityLootEvent` with the entity snapshot and item/count drop list. The event currently exposes calculated drops to plugins; spawning collectible item actors in the world is still pending.
- `recipes/*.json`: shaped and shapeless recipe definitions; 2×2/3×3 shaped matching (including offsets and mirroring) and shapeless ingredient matching.
- `trading/*.json` or `trading_tables/*.json`: tier/trade JSON is retained for integrations.
- Script modules declared in `manifest.json` and JavaScript files under `scripts/` are validated, bounded and indexed.

The script catalog is **not** a JavaScript execution engine and does not expose the Bedrock `@minecraft/server` API. Script files are not executed. Trading definitions are indexed but villager trade sessions, inventory payment and synchronization are not implemented. Recipe matching is not yet wired to the complete Bedrock crafting UI/inventory transaction flow. Loot rolls are connected to entity death and exposed to PHP plugins, but physical collectible item entities, pickup, despawn and item merge are not yet implemented.

### Molang subset

Entity event response objects can use a textual `condition` expression. The evaluator supports arithmetic, comparisons, boolean operators, ternary expressions, variables and common `math.*` functions (`abs`, `floor`, `ceil`, `round`, `sqrt`, `sin`, `cos`, `min`, `max`, `pow`, `clamp`, `mod`). Entity property and query variables are exposed to these conditions. This is a bounded subset, not the complete Bedrock Molang language.

Entity component identifiers for movement and physical attributes are also recognized and retained; only components with runtime handlers are simulated. The support matrix is deliberately explicit: recognized raw JSON does not imply vanilla gameplay parity.


## Villager trade runtime

Behavior Pack trade tables under `trading/` or `trading_tables/` are loaded into the server trade registry. PHP plugins can open a server-authoritative session and query/execute offers through `pocketmine\entity\VillagerTradeAPI`:

```php
use pocketmine\entity\VillagerTradeAPI;

VillagerTradeAPI::open($player, $villagerUuid, "PowerTodiumDemo:farmer", 0);
$offers = VillagerTradeAPI::getOffers($player);
$success = VillagerTradeAPI::execute($player, $villagerUuid, 0);
VillagerTradeAPI::close($player);
```

A successful trade validates the session's villager, tier, offer index, remaining uses, player inventory costs, and reward capacity before committing the inventory update. The PHP API is an integration point for plugins; it does not yet implement the native Bedrock villager trading screen or client-side trade packet synchronization.
