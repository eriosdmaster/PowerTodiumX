# Bedrock protocol coverage

The server uses the PowerNukkitX Protocol codec fork (`org.powernukkitx.protocol:bedrock-codec`),
with CloudburstMC packet/data APIs and the versioned `Bedrock_v2259.CODEC`. NetherNet remains the
transport; the server gameplay model is authoritative.

## Target

- Game version: Minecraft Bedrock 1.26.70
- Network protocol: 2259
- Transport: NetherNet (no RakNet listener)

## Codec coverage and packet ingress

- The PowerNukkitX `Bedrock_v2259.CODEC` is the versioned wire-format authority for protocol 2259. It supplies packet definitions, packet IDs, packet factories and serializers/deserializers for the packet families registered by that release.
- All encrypted serverbound game packets are passed through the v2259 decoder with `PacketRecipient.SERVER`; they are not restricted to the small set of packet classes with native gameplay handlers.
- Every successfully decoded serverbound packet can be observed by PHP plugins through the cancellable `powertodium\\event\\protocol\\BedrockPacketReceiveEvent` event. Payload fields: `protocol`, `gameVersion`, `packetId`, `packetClass`, `direction` (`SERVERBOUND`) and `player` (`name`, `xuid`, `uuid`). Returning cancellation prevents subsequent built-in dispatch for that packet.
- The PHP event now includes a bounded, read-only `packet` snapshot with supported primitive, enum, collection, vector and protocol-data fields. This gives plugins structured packet data instead of only a Java class name; it does not automatically apply gameplay state changes.
- `BedrockCodecCatalog` enumerates the selected codec registry at startup and reports its registered packet definitions. Registry presence means wire codec support, not server gameplay support.

## Implemented transport and gameplay handlers

- NetherNet ingress, protocol negotiation, Login and encryption handshake.
- Resource-pack info/stack response for the empty required-pack set.
- Protocol-2259 virtual-container open/close handshake with deferred-open confirmation.
- Armor-visibility requests update the actor HIDE_ARMOR flag.
- Online music requests receive an explicit NOT_FOUND response when no signed online audio catalog is configured.
- StartGame bootstrap, initial chunk stream and requested chunk radius.
- PlayerAuthInput/MovePlayer movement validation, teleport and player action flags.
- PlayerList/AddPlayer/RemoveActor replication, verified login skin payloads, player movement, health/hunger attributes, armor visibility and held-item equipment.
- Verified client-data skin decoding, player-list entries, AddPlayer/RemoveActor replication, player MovePlayer broadcasts, and health/hunger attribute updates.
- Player block break/place and server block-update broadcast.
- InventoryContent/PlayerHotbar/MobEquipment synchronization with per-slot server ItemStackNetId values.
- ItemStackRequest/ItemStackResponse for validated hotbar/inventory and opened normal/virtual container TAKE, PLACE, SWAP, DESTROY and CONSUME operations. Client stack network IDs are checked against authoritative slot IDs.
- Item-use-on-actor attack requests for runtime entities.
- CommandRequest, hotbar/equipment selection and modal-form responses.
- Scoreboard objective/score and modal-form request packet output.
- Actor spawn, absolute movement and removal for behavior-pack entities.

## Decoded but not fully implemented

The versioned codec can decode more packet classes than the server currently simulates. The generic PHP receive event is an observation/cancellation hook, not an implementation of the packet's gameplay semantics. Remaining work includes:
- ItemStackRequest/Response now validates and applies common player-inventory actions; container-window mapping, armor/offhand/cursor, creative output, dropping, crafting and specialized recipe actions still need dedicated processors.
- Full container open/close/content synchronization and all crafting UI/recipe-book packets.
- Skin-change packets, armor/offhand equipment slots, full player metadata/effects, death/respawn, player persistence and complete game-mode/ability synchronization.
- Entity metadata/attributes/equipment, all actor interaction modes, player combat and complete behavior-pack action coverage.
- The server now generates seeded terrain, serializes all 24 vertical subchunks, stores modified/loaded chunks in checksummed per-chunk files, and computes cached server-side sky/block light. Full vanilla terrain/biome parity, client-compatible lighting updates, block entities, structures, incremental subchunk updates, world migration and dimension transfer remain incomplete.
- Non-empty resource pack transfer, chunked downloads and pack stack validation.
- Maps, emotes, camera, education/editor, telemetry, matchmaking and optional feature packet families.

A decoded packet is not considered supported gameplay until the handler validates it,
applies the authoritative state change, sends the required response/update and has
regression coverage. Unhandled packets remain visible in dispatcher diagnostics.

## Compatibility policy

Protocol IDs and fields are versioned. Do not copy packet IDs or layouts from older
Bedrock versions into the 1.26.70 profile. A protocol update must update the codec
dependency, profile metadata and packet-level regression tests together.
