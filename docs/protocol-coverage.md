# Bedrock protocol coverage

## Target

- Game version: Minecraft Bedrock 1.26.70
- Network protocol: 2259
- Transport: NetherNet (no RakNet listener)

## Implemented transport and gameplay handlers

- NetherNet ingress, protocol negotiation, Login and encryption handshake.
- Resource-pack info/stack response for the empty required-pack set.
- StartGame bootstrap, initial chunk stream and requested chunk radius.
- PlayerAuthInput/MovePlayer movement validation, teleport and player action flags.
- Player block break/place and server block-update broadcast.
- Inventory slot transactions in the supported container/inventory subset.
- Item-use-on-actor attack requests for runtime entities.
- CommandRequest, hotbar/equipment selection and modal-form responses.
- Scoreboard objective/score and modal-form request packet output.
- Actor spawn, absolute movement and removal for behavior-pack entities.

## Decoded but not fully implemented

The versioned codec can decode more packet classes than the server currently simulates. Remaining work includes:
- Full ItemStackRequest/ItemStackResponse semantics, armor/offhand/cursor and every container transaction.
- Full container open/close/content synchronization and all crafting UI/recipe-book packets.
- Player attributes/health replication, player death/respawn, skin and metadata synchronization.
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
