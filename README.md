# PowerTodiumX

Independent Minecraft: Bedrock Edition server foundation in Java.

> **Status: early networking/data foundation; not yet a playable survival server.**

## Baseline
- Java 25 / Gradle 9.2.1+
- Bedrock 1.26.70 and 1.26.71: protocol **2259**
- NetherNet (WebRTC) is the transport. The PowerNukkitX codec is used only for packet serialization; its RakNet connection module is not included.
- BedrockExtractor release assets are downloaded and SHA-256 verified.

## Modules
| Module | Responsibility |
|---|---|
| `:server` | Lifecycle, NetherNet listener, login and protocol packet serialization |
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
Use `--update-data latest` for the latest stable extractor release. The updater downloads release assets into a staging directory, reads the manifest fields (`bdsVersion`, `releaseTag`, `protocol`, `sha256`), verifies each file, and only then swaps the active data directory.

At startup, the server verifies and loads the real BedrockExtractor 1.26.70 release assets: biomes.json, item_palette.json, creative_items.json, recipes.json, block_tags.json, item_tags.json, mappings_biomes.json, trim_data.json, voxel_shapes.json and disconnection_error_messaging.json. It also parses block_palette.nbt and loads block_definitions.nbt, biome_definitions.nbt, entity_identifiers.nbt and item_components.nbt when present. This is the actual release schema; assets are not assumed to be compressed JSON.

## Start
```sh
gradle :server:run --args="--data-dir=gamedata --port=19132 --name=PowerTodiumX --max-players=20"
```
NetherNet uses HTTP signaling and WebRTC/ICE/DTLS/SCTP. Open both TCP and UDP on the configured port. The operator key is generated at `identity/nethernet-operator.pem`; keep it between restarts so clients retain the same trust identity.

## Current login and packet pipeline

The current pre-game pipeline implements the Bedrock 1.26.70 (protocol 2259) RequestNetworkSettings exchange, strict Login packet parsing, ES384 verification for the legacy three-token Mojang certificate chain, and the P-384 ECDH / AES-256-CFB8 server handshake. Modern multiplayer OIDC tokens are deliberately rejected until a trusted OIDC/JWKS verifier is configured.

The server now includes the PowerNukkitX protocol-2259 codec as a packet serializer, without importing its RakNet connection pipeline. This provides the correct version-specific serializers for upcoming ResourcePacksInfo, ResourcePackStack and StartGame packets.

## Still not implemented

- Modern Xbox Live multiplayer OIDC/JWKS verification.
- Resource-pack negotiation and response handling.
- Sending StartGame and the required biome/item/block component registries to clients.
- Decoding the BedrockExtractor block palette NBT into runtime block definitions.
- Chunk generation/serialization, movement, inventory, commands and gameplay.

The encrypted login handshake currently ends at LoginSuccess. This repository milestone is not a claim of successful in-game joining or a playable server.

See [PowerNukkitX Protocol](https://github.com/PowerNukkitX/Protocol), [Mojang's Bedrock protocol reference](https://mojang.github.io/bedrock-protocol-docs/1.26.70/) and [BedrockExtractor](https://github.com/PowerNukkitX/BedrockExtractor).
