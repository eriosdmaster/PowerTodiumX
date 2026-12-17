# PHP plugins — PocketMine-style API

PowerTodiumX loads PHP plugins from folders in \`plugins/\`. Each plugin has a \`plugin.yml\` manifest and PHP source under \`src/\`. The public PHP namespace intentionally follows PocketMine conventions (\`pocketmine\plugin\PluginBase\`, \`pocketmine\event\Listener\`, \`pocketmine\player\Player\`, \`pocketmine\command\Command\`).

## Requirements

- PHP CLI 8.2 or newer available as \`php\` on PATH.
- Java 25 and the normal PowerTodiumX runtime requirements.
- PHP plugins are trusted server-side code. They execute in a separate PHP process, but this is **not** an OS sandbox. Only install plugins whose source you trust.

Override the PHP executable with \`-Dpowertodium.php=/path/to/php\`.

## Folder layout

\`\`\`text
plugins/
└── HelloWorld/
    ├── plugin.yml
    └── src/
        └── Main.php
plugin_data/
└── HelloWorld/
\`\`\`

## plugin.yml

\`\`\`yaml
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
\`\`\`

## Example plugin

\`\`\`php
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
\`\`\`

## Implemented API surface

- \`PluginBase\`: \`onLoad\`, \`onEnable\`, \`onDisable\`, \`onCommand\`, \`getServer\`, \`getName\`, \`getDescription\`, \`getDataFolder\`, \`getLogger\`, \`getScheduler\`, enabled state.
- \`PluginManager\`: \`registerEvents()\`, \`getPlugin()\`, \`getPlugins()\`.
- Events: \`Event\`, \`CancellableEvent\`, \`PlayerJoinEvent\`, \`PlayerQuitEvent\`, \`PlayerChatEvent\`, \`EntitySpawnEvent\`, \`EntityDamageEvent\`, \`ServerStartedEvent\`, \`ServerStopEvent\`.
- Commands: \`Command\`, \`CommandSender\`, manifest command registration and \`onCommand()\`.
- Players: \`Player\` name/XUID/UUID/world accessors, message, permission, teleport and kick API methods.
- Scheduler: immediate-next-tick, delayed and repeating tasks, cancellation.
- Logging and per-plugin data directories.
- Java host hooks for event dispatch, command dispatch and scheduler ticks.

## Bedrock protocol receive event

Plugins may subscribe to the server's generic decoded-packet event:

- Event name: `powertodium\\event\\protocol\\BedrockPacketReceiveEvent`
- `protocol`: negotiated Bedrock protocol number (2259).
- `gameVersion`: protocol profile game version.
- `packetId`: numeric packet identifier from the selected codec.
- `packetClass`: fully qualified decoded Cloudburst packet class.
- `direction`: `SERVERBOUND`.
- `player`: authenticated player name, XUID and session UUID when available.

The event is cancellable. Cancelling it prevents the packet from reaching the built-in packet dispatcher. This is useful for packet auditing, custom validation and blocking unsupported client actions. It does **not** mean the server implements the packet's vanilla gameplay behavior, and the event intentionally exposes metadata rather than arbitrary Java packet objects to the PHP process.

## Compatibility boundary

This is a PocketMine-shaped compatibility layer, not the PocketMine-MP implementation and not yet a drop-in replacement for every PMMP plugin. The current NetherNet transport does not yet expose a complete player/session/world API. Consequently online-player enumeration, player lookup, actual player message delivery/teleport/kick, world access, inventory, forms, blocks, items, permissions attachments, full Config/YAML handling, plugin phar loading, async tasks and many PMMP events are not implemented. Those methods must not be treated as live gameplay functionality until the matching server subsystems are connected.

PHP plugins are loaded before the transport starts. The host ticks the PHP scheduler at 20 ticks per second. Event and command dispatch methods are exposed by the manager for the future gameplay pipeline; the current transport does not yet emit all player/entity events or route chat commands into this manager.
