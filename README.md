# PowerTodiumX

Independent Minecraft: Bedrock Edition server foundation in Java, targeting Bedrock 1.26.70 / protocol 2259.

> **Status:** networking, extracted game data, behavior-pack entity runtime and a PHP plugin foundation are under active development. This is not yet a playable survival server.

## Requirements
- JDK 25 and Gradle 9.2.1+
- PHP CLI 8.2+ to load PHP plugins (optional if no PHP plugins are installed)
- BedrockExtractor data for the exact target protocol

## Build
```sh
gradle clean test build
```

## Bedrock data
Download and verify the matching BedrockExtractor release:
```sh
gradle :server:run --args="--update-data 1.26.70"
```
The updater restores flat GitHub release assets to manifest paths, verifies SHA-256, then atomically swaps the data directory. Runtime registries load the real block palette NBT and JSON assets (items, biomes, recipes, creative inventory, tags, trim data, voxel shapes and disconnect messages).

## Run
```sh
gradle :server:run --args="--data-dir=gamedata --port=19132 --name=PowerTodiumX --max-players=20"
```
Optional behavior packs:
```sh
gradle :server:run --args="--data-dir=gamedata --behavior-packs=behavior_packs"
```
Optional PHP plugins:
```sh
gradle :server:run --args="--data-dir=gamedata --plugins-dir=plugins --plugin-data-dir=plugin_data"
```
See [docs/plugins-php.md](docs/plugins-php.md) for the PHP API and complete starter plugin example.

## Entity runtime

Behavior Pack loading supports `entities/**/*.json` and `spawn_rules/**/*.json`, with duplicate-identifier checks, component/group state, entity properties, nested event execution, event response dispatch, weighted spawn rules and basic filters.

The runtime now also includes:
- Entity actors with per-instance position and health state.
- Bounded A* navigation on a horizontal block grid, including diagonal corner-cut prevention.
- Basic target acquisition, melee attack cooldowns and random-stroll behavior when those behavior components are declared.
- Herd-size selection and global/per-identifier spawn caps.
- `EntityWorldAccess`, an adapter boundary for block collision, living targets, damage, entity lifecycle and event actions.

The world adapter is deliberate: the repository does not yet contain a complete chunk/world/player implementation. The AI and spawn controllers are testable runtime foundations, but they are **not yet connected to live Bedrock chunks, player sessions, world ticking or entity network packets**. Advanced Bedrock AI goals, navigation modes, line-of-sight, vertical pathfinding, sensors, target filters, equipment, damage sources and all component semantics remain incomplete.

## PHP plugin API

PHP is the intended high-level plugin language. The loader reads `plugin.yml`, resolves hard dependencies, creates per-plugin data directories, starts a PHP CLI worker, and provides a PocketMine-shaped API in the `pocketmine\\*` namespaces. Implemented areas include PluginBase lifecycle hooks, typed event listeners, basic commands, player wrappers, permissions checks, logging and repeating/delayed tasks.

The PHP worker runs as a separate process and communicates with Java over line-delimited JSON RPC. This is a process boundary, **not a security sandbox**: plugins execute with the server process user's operating-system permissions. Install only trusted PHP code.

The API is currently a compatibility subset, not a promise that arbitrary PocketMine-MP 5 plugins will run unchanged. The actual NetherNet server still lacks a complete player/world API, so online-player lookup, real player message delivery, teleport/kick, inventory, forms, world/block/item APIs, full permissions, YAML Config, PHAR loading, async tasks and many event sources are pending. The current transport does not yet route in-game commands or all player/entity events to plugins. See the PHP API documentation for the exact boundary.

## Protocol and networking status

The current pre-game pipeline supports Bedrock protocol 2259 RequestNetworkSettings, Login envelope parsing, legacy Mojang ES384 chain validation, modern Franchise multiplayer JWT/JWKS verification, P-384 ECDH and AES-256-CFB8 encryption. NetherNet provides the transport; the PowerNukkitX protocol codec is used as a serializer dependency, not as a RakNet listener.

Still required for an in-game join and playable server:
- Resource-pack negotiation and response handling.
- StartGame and all required runtime registries sent to clients.
- Chunk serialization, world generation and chunk streaming.
- Player session, movement, inventory, commands, blocks and gameplay integration.
- Entity runtime integration with live worlds and Bedrock entity packets.

An encrypted login handshake is not equivalent to a completed Bedrock join. This project milestone does not claim a playable server.

## References
- [PocketMine-MP API documentation](https://apidoc.pmmp.io/)
- [PocketMine-MP plugin documentation](https://doc.pmmp.io/en/rtfd/developers/plugin-docs/)
- [BedrockExtractor](https://github.com/PowerNukkitX/BedrockExtractor)
- [PowerNukkitX Protocol](https://github.com/PowerNukkitX/Protocol)
