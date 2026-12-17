# Bedrock protocol coverage

## Target

- Game version: Minecraft Bedrock 1.26.70
- Network protocol: 2259
- Transport: NetherNet (no RakNet listener)

## Implemented transport and gameplay handlers

- NetherNet ingress, protocol negotiation, Login and encryption handshake.
- Resource-pack info/stack response for the empty required-pack set.
- Protocol-2259 virtual-container open/close handshake with deferred-open confirmation.
- Armor-visibility requests update the actor HIDE_ARMOR flag.
- Online music requests receive an explicit NOT_FOUND response when no signed online audio catalog is configured.
- StartGame bootstrap, initial chunk stream and requested chunk radius.
- PlayerAuthInput/MovePlayer movement validation, teleport and player action flags.
- Verified client-data skin decoding, player-list entries, AddPlayer/RemoveActor replication, player MovePlayer broadcasts, and health/hunger attribute updates.
- Player block break/place and server block-update broadcast.
- InventoryTransactionPacket slot transactions and ItemStackRequest/ItemStackResponse for validated player hotbar/inventory TAKE, PLACE, SWAP, DESTROY and CONSUME operations.
- Item-use-on-actor attack requests for runtime entities.
- CommandRequest, hotbar/equipment selection and modal-form responses.
- Scoreboard objective/score and modal-form request packet output.
- Actor spawn, absolute movement and removal for behavior-pack entities.

## Decoded but not fully implemented

The versioned codec can decode more packet classes than the server currently simulates. Remaining work includes:
- ItemStackRequest/Response now validates and applies common player-inventory actions; container-window mapping, armor/offhand/cursor, creative output, dropping, crafting and specialized recipe actions still need dedicated processors.
- Full container open/close/content synchronization and all crafting UI/recipe-book packets.
- Player movement replication, skin change packets, armor/offhand equipment replication, full player metadata/effects, death/respawn and persistence of player data.
- Entity metadata/attributes/equipment, all actor interaction modes, player combat and complete behavior-pack action coverage.
- Full chunk streaming, subchunk/block-entity/light updates, world persistence and dimension transfer.
- Non-empty resource pack transfer, chunked downloads and pack stack validation.
- Maps, emotes, camera, education/editor, telemetry, matchmaking and optional feature packet families.

A decoded packet is not considered supported gameplay until the handler validates it,
applies the authoritative state change, sends the required response/update and has
regression coverage. Unhandled packets remain visible in dispatcher diagnostics.

## Compatibility policy

Protocol IDs and fields are versioned. Do not copy packet IDs or layouts from older
Bedrock versions into the 1.26.70 profile. A protocol update must update the codec
dependency, profile metadata and packet-level regression tests together.
