# PowerTodiumX

Independent Minecraft: Bedrock Edition server foundation in Java.

> **Status: early networking/data/entity-runtime foundation; not yet a playable survival server.**

## Baseline
- Java 25 / Gradle 9.2.1+
- Bedrock 1.26.70 and 1.26.71: protocol **2259**
- NetherNet (WebRTC) is the transport. The PowerNukkitX codec is used only for packet serialization; its RakNet connection module is not included.
- BedrockExtractor release assets are downloaded and SHA-256 verified.

## Modules
| Module | Responsibility |
|---|---|
| `:server` | Lifecycle, NetherNet listener, login, entity runtime and protocol packet serialization |
| `:bedrock-data` | Extractor release downloader, integrity verification and runtime registries |
| `:bedrock-protocol` | Protocol 2259 profile and initial packet primitives |
| `:plugin-api` | Java plugin contracts |
| `:script-runtime` | JavaScript runtime boundary |

## Build
Requires JDK 25 and Gradle 9.2.1+.
```sh
gradle clean test build
```

## Download BedrockExtractor data
```sh
gradle :server:run --args="--update-data 1.26.70"
```
Use `--update-data latest` for the latest stable extractor release. The updater downloads the flat GitHub release assets, restores each file to the exact path recorded in the manifest (for example `gamedata/block_palette.nbt`), verifies SHA-256, and only then swaps the active data directory.

At startup, the server verifies and loads the real BedrockExtractor 1.26.70 release assets: biomes.json, item_palette.json, creative_items.json, recipes.json, block_tags.json, item_tags.json, mappings_biomes.json, trim_data.json, voxel_shapes.json and disconnection_error_messaging.json. It also parses block_palette.nbt and loads block_definitions.nbt, biome_definitions.nbt, entity_identifiers.nbt and item_components.nbt when present. This is the actual release schema; assets are not assumed to be compressed JSON.

## Behavior-pack entity runtime

The server now has a data-driven entity foundation that loads `entities/**/*.json` and `spawn_rules/**/*.json` from a Behavior Pack folder (or a folder containing multiple packs). Enable it with:

```sh
gradle :server:run --args="--data-dir=gamedata --behavior-packs=behavior_packs --port=19132"
```

The entity runtime includes:
1. Entity definition validation and identifier registry, including spawnable/summonable flags and runtime identifiers.
2. Component and component-group storage. Component handlers are registered centrally; health, movement, attack, scale, variant, mark_variant, skin_id and type_family currently update runtime state. Unknown component JSON is preserved rather than silently discarded.
3. Attribute state for health, movement, attack and scale, plus declared entity properties with defaults, type checks and allowed-value validation.
4. Event execution for sequence/randomize, component-group add/remove, nested event triggers, property changes and action responses (queue_command, spawn_entity, play_sound, emit_particle and transform_to) through an explicit action sink.
5. Spawn-rule loading and weighted candidate selection with biome/tag, brightness, difficulty, height, surface/underground and block filters, plus herd and spawn-event metadata.

**Important runtime boundary:** this is not the complete Bedrock entity simulation. Components without a runtime handler are retained and reported at startup; AI goals, navigation, damage simulation, filters not listed above, density limits, world integration and actual entity network spawning are not implemented yet. Event action responses are emitted to an action sink; they do not execute server commands or spawn network entities by themselves.

## Start
```sh
gradle :server:run --args="--data-dir=gamedata --port=19132 --name=PowerTodiumX --max-players=20"
```
NetherNet uses HTTP signaling and WebRTC/ICE/DTLS/SCTP. Open both TCP and UDP on the configured port. The operator key is generated at `identity/nethernet-operator.pem`; keep it between restarts so clients retain the same trust identity.

## Current login and packet pipeline

The current pre-game pipeline implements the Bedrock 1.26.70 (protocol 2259) RequestNetworkSettings exchange, strict Login envelope parsing, ES384 verification for the legacy Mojang certificate chain, and modern Franchise multiplayer token verification. The modern verifier fetches RSA signing keys from the Franchise JWKS endpoint, enforces RS256, issuer, audience, expiry and not-before claims, then verifies the client-data JWT with the token-bound cpk public key. The P-384 ECDH / AES-256-CFB8 handshake uses that verified cpk, binding the authenticated identity to possession of the private key.

The server now includes the PowerNukkitX protocol-2259 codec as a packet serializer, without importing its RakNet connection pipeline. This provides the correct version-specific serializers for upcoming ResourcePacksInfo, ResourcePackStack and StartGame packets.

## Still not implemented

- Resource-pack negotiation and response handling.
- Sending StartGame and the required biome/item/block component registries to clients.
- Decoding the BedrockExtractor block palette NBT into runtime block definitions.
- Chunk generation/serialization, movement, inventory, commands and gameplay.
- Full Bedrock component/AI/filter execution and integration of entity instances with world ticking and network spawning.

The encrypted login handshake is verified, but the current transport still does not complete resource-pack negotiation, send the required StartGame registries, or stream chunks. This repository milestone is not a claim of successful in-game joining or a playable server.

See [PowerNukkitX Protocol](https://github.com/PowerNukkitX/Protocol), [Mojang's Bedrock protocol reference](https://mojang.github.io/bedrock-protocol-docs/1.26.70/) and [BedrockExtractor](https://github.com/PowerNukkitX/BedrockExtractor).
