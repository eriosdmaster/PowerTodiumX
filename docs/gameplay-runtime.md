# Gameplay runtime and integration status

The authoritative gameplay model is in `server/src/main/java/org/powertodium/server/gameplay/GameplayRuntime.java`.
The service layer is in `GameplayServices.java`; Bedrock packet conversion is in
`BedrockGameplayPacketAdapter.java`; entity AI/network bridging is in
`server/src/main/java/org/powertodium/server/entity/GameplayEntityWorldAccess.java`.

## Implemented in this branch

- Player session lifecycle, XUID/name identity, quit handling and online-player queries.
- Server-validated movement and teleport, build-height/chunk/collision checks, sprint/sneak flags and hotbar selection.
- 36-slot player inventory, atomic slot transactions, stack insertion/removal and PHP inventory facade.
- Persistent block changes, break/place range checks, block runtime-state resolution and UpdateBlock broadcasts.
- Container data model with revision-checked deposit/withdraw operations.
- BedrockExtractor recipe ingestion and transactional shapeless crafting.
- Behavior-pack entity loading, AI tick loop, target selection, pathfinding, melee damage, actor spawn/move/remove packets and entity events.
- PHP command dispatch, plugin command permissions, player events, cancellable movement/block/damage events, forms, form responses, scoreboards, inventory, crafting, containers and entity helpers.
- NetherNet handlers for resource-pack response, chunk-radius, movement, player actions, inventory transactions, command requests, actor-use transactions, hotbar/equipment and form responses.

## Explicit limitations

This is not yet complete PocketMine-MP parity or complete protocol-2259 gameplay coverage. In particular:
- Container state is authoritative on the server, but the full Bedrock chest/container UI and all container transaction types are not yet synchronized.
- Crafting currently loads the supported recipe subset; shaped recipes, recipe-book state, smithing, brewing and all special crafting flows need dedicated handlers.
- Inventory handling does not yet cover every ItemStackRequest/response, creative-mode transaction, armor/offhand/cursor and complex multi-container action.
- Entity metadata/attributes, player-versus-player combat, all entity interactions, natural spawn scheduling, loot/equipment and all behavior-pack components are not complete.
- Full chunk persistence/generation, lighting, block entities, subchunk updates and world save migration are still pending.
- Resource packs with actual content, map data, emotes, camera, education/editor, telemetry and matchmaking packet families remain unsupported.

The CI build and unit tests are the automated verification boundary. A successful build does not replace a real Bedrock 1.26.70 client interoperability test. Never trust client-supplied position, health, inventory or block state without server-side validation.
