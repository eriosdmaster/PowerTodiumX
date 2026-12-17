# PowerTodiumX

Independent Minecraft: Bedrock Edition server foundation in Java, targeting Bedrock 1.26.70 / protocol 2259.

> **Status:** encrypted login, resource-pack negotiation, StartGame registry sequence and a basic flat-world chunk stream are implemented. This is still an early server foundation, not a complete survival server, and a live Bedrock 1.26.70 end-to-end join has not yet been verified.

## Requirements
- JDK 25 and Gradle 9.2.1+
- PHP CLI 8.2+ to load PHP plugins (optional when no PHP plugins are installed)
- BedrockExtractor data for the exact target protocol

## Build
    gradle clean test build

## Bedrock data
Download and verify the matching BedrockExtractor release:

    gradle :server:run --args="--update-data 1.26.70"

The updater restores flat GitHub release assets to manifest paths, verifies SHA-256, then atomically swaps the data directory. Runtime registries load the real block palette NBT and JSON assets (items, biomes, recipes, creative inventory, tags, trim data, voxel shapes and disconnect messages), plus block definitions, biome definitions, entity identifiers and item component NBT.

## Run

    gradle :server:run --args="--data-dir=gamedata --port=19132 --name=PowerTodiumX --max-players=20"

Optional behavior packs (including custom item/block definitions and `.mcfunction` files):

    gradle :server:run --args="--data-dir=gamedata --behavior-packs=examples/behavior_packs"

Optional PHP plugins:

    gradle :server:run --args="--data-dir=gamedata --plugins-dir=plugins --plugin-data-dir=plugin_data"

See [docs/plugins-php.md](docs/plugins-php.md) for the PHP API and complete starter plugin example. The public PHP namespace is `todium\\`. See [docs/ui-api.md](docs/ui-api.md) for forms, DDUI and scoreboards.

Resource and behavior packs (`.zip`, `.mcpack`, `.mcaddon` or unpacked pack folders) go in `resource_packs/` and `examples/behavior_packs/` respectively. See [docs/resource-packs.md](docs/resource-packs.md) for stack order, encryption keys, required packs and transfer settings.

## Bedrock join and world bootstrap

The encrypted login path now continues through the early Bedrock join sequence:

1. Sends ResourcePacksInfo with manifest UUID/version/size metadata for loaded resource and behavior packs.
2. Handles client pack selection, sends ResourcePackDataInfo, serves requested ResourcePackChunkData chunks, and sends separate behavior/resource stack lists.
3. Sends StartGame configured for a survival Overworld spawn.
4. Sends the extracted item component registry, compressed biome definitions, actor identifiers, and creative inventory.
5. Sends a protocol-2259 LevelChunk for the spawn chunk and answers RequestChunkRadius with a bounded radius stream.

The starter world is intentionally simple and deterministic: a stone floor, bedrock bottom, air-filled subchunks and the plains biome. Block network IDs are FNV-1a hashes computed from the real BedrockExtractor block-state NBT, matching the blockNetworkIdsAreHashes StartGame flag. Chunk data uses subchunk v9 block palettes, the 24 overworld biome sections, border-block count and an empty block-entity NBT list.

This is a minimal bootstrap, not full world generation. Natural terrain, persistence, lighting, heightmaps, structures, block entities, dynamic block updates, subchunk requests, player movement and complete gameplay are still missing. Resource/behavior pack archives are now offered to clients and transferred through the Bedrock chunk protocol. Client rendering still depends on valid pack contents: custom item/block definitions must include the matching Bedrock JSON, textures, atlases, models and geometry in a compatible pack. The built-in Behavior Pack command runtime remains a limited server-side subset; transferring a pack does not implement its complete client-side script/Molang/component semantics.

## Entity runtime

Behavior Pack loading supports entities/**/*.json and spawn_rules/**/*.json, with duplicate-identifier checks, component/group state, entity properties, nested event execution, event response dispatch, weighted spawn rules and basic filters.

The runtime also includes:
- Entity actors with per-instance position and health state.
- Bounded A* navigation on a horizontal block grid, including diagonal corner-cut prevention.
- Basic target acquisition, melee attack cooldowns, damage/death events and random-stroll behavior when those behavior components are declared.
- Herd-size selection and global/per-identifier spawn caps.
- EntityWorldAccess, an adapter boundary for block collision, living targets, damage, entity lifecycle and event actions.

The AI and spawn controllers are testable runtime foundations, but they are not yet connected to live Bedrock chunks, player sessions, world ticking or entity network packets. Advanced Bedrock AI goals, vertical pathfinding, line-of-sight, sensors, target filters, equipment, damage sources and all component semantics remain incomplete.

## PHP plugin API

PHP is the intended high-level plugin language. The loader reads plugin.yml, resolves hard dependencies, creates per-plugin data directories, starts a PHP CLI worker, and provides a Todium-shaped API in the todium namespaces. Implemented areas include PluginBase lifecycle hooks, typed event listeners, basic commands, player wrappers, permissions checks, logging and repeating/delayed tasks.

The PHP worker runs as a separate process and communicates with Java over line-delimited JSON RPC. This is a process boundary, not a security sandbox: plugins execute with the server process user's operating-system permissions. Install only trusted PHP code.

The PHP API uses the `todium\\` namespace. It is a native PowerTodiumX API and is not a promise that arbitrary PocketMine-MP 5 plugins will run unchanged. Player message delivery, teleport/kick, inventory operations, forms, basic command dispatch, custom item/block registration and selected gameplay events are connected. Complete world/block APIs, all player/entity event sources, permission attachments, YAML Config, PHAR loading, async tasks and full PMMP command compatibility remain pending. See the PHP API documentation for the exact boundary.

## Protocol and networking status

The pre-game pipeline supports Bedrock protocol 2259 RequestNetworkSettings, Login envelope parsing, legacy Mojang ES384 chain validation, modern Franchise multiplayer JWT/JWKS verification, P-384 ECDH and AES-256-CFB8 encryption. NetherNet provides the transport; the PowerNukkitX protocol codec is used as a serializer dependency, not as a RakNet listener.

Not yet implemented: persistent world storage, natural terrain generation, player movement validation, inventory, block breaking/placing, commands from live sessions, complete entity spawning/ticking and production-ready gameplay. An encrypted handshake and initial chunk stream are not a claim of full playability. A real client join test is still required.

## References
- [PocketMine-MP API documentation](https://apidoc.pmmp.io/)
- [PocketMine-MP plugin documentation](https://doc.pmmp.io/en/rtfd/developers/plugin-docs/)
- [BedrockExtractor](https://github.com/PowerNukkitX/BedrockExtractor)
- [PowerNukkitX Protocol](https://github.com/PowerNukkitX/Protocol)


## Custom content and behavior functions

PHP plugins can register custom definitions with `todium\\item\\CustomItemRegistry` and `todium\\block\\CustomBlockRegistry`. The server assigns item runtime IDs after the vanilla palette, includes custom items in the item registry and creative inventory, appends custom block states to StartGame and chunk palettes, and applies custom block solidity to collision checks. See [docs/plugins-php.md](docs/plugins-php.md) and [the CustomContent example](examples/plugins/CustomContent).

Behavior packs are indexed for `items/`, `blocks/`, `functions/` and `scripts/`. The Rhino runtime executes JavaScript entry points and exposes an initial `@minecraft/server` compatibility layer for world, dimensions, players, events, dynamic properties and tick scheduling. This is not yet the complete official Script API: live entity/block/inventory adapters, full event coverage, `@minecraft/server-ui`, persistence and the remaining official modules still need implementation. See [JavaScript Script API compatibility](docs/script-api.md).
