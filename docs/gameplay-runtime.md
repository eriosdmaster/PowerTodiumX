# Gameplay runtime integration status

PowerTodiumX now has an authoritative gameplay domain layer in
`server/src/main/java/org/powertodium/server/gameplay/GameplayRuntime.java`.

It provides:
- player session lifecycle and session-scoped permissions;
- bounded, server-validated movement and teleport;
- 36-slot inventory storage, stacking, insertion and removal;
- block break/place validation with range, height, chunk and event checks;
- entity state, spawning, damage, death and cancellation events;
- a tick counter and a PHP event callback boundary.

## Important integration boundary

This runtime is the gameplay authority, not a claim that every Bedrock 1.26.70
packet has already been wired to it. The current NetherNet ingress still needs
typed handlers for PlayerAuthInput/MovePlayer, inventory transactions,
player actions, entity interactions, command requests, forms and the remaining
protocol-2259 packet families. Packet-specific decoding/encoding must be added
against the exact Cloudburst v2259 API and validated with a real 1.26.70 client.

The PHP callback boundary is available to the server adapter. Existing PHP
plugins are not yet automatically granted full PocketMine-MP parity: forms,
scoreboards, containers, crafting recipes, permission attachments and player
objects still require their protocol adapters and API facades.

No client-provided position, health, inventory or block state should be trusted
without validation in this runtime.
