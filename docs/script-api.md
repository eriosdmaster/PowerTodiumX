# JavaScript Script API compatibility

PowerTodiumX targets Bedrock 1.26.70 / protocol 2259. The official stable Script API reference for the 1.26.70 line documents `@minecraft/server` 2.11.0. This repository uses that version as the compatibility target; it does **not** claim complete API parity yet.

Reference: [Microsoft Learn — @minecraft/server](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/minecraft-server?view=minecraft-bedrock-stable).

## Runtime

- Rhino ES6 executes behavior-pack JavaScript entry points in a restricted scope.
- Java host classes are not exposed to scripts.
- Supports named, namespace, default and side-effect imports from `@minecraft/server` and `@minecraft/server-ui`, plus relative `.js` imports within the same behavior pack. Modules are cached per runtime and imports escaping the pack directory are rejected. Full ECMAScript module live-binding and circular-initialization semantics are not yet implemented.
- Supports `console.log/warn/error`.
- `system.run`, `system.runTimeout`, `system.runInterval`, `system.clearRun`, and `system.currentTick` use the server tick scheduler.
- `world.getPlayers()`, `world.getAllPlayers()`, `world.getEntity()`, `world.sendMessage()`, and `world.getDimension()` are connected to live server state.
- `Dimension.getPlayers()`, `getEntities()`, `getBlock()`, `spawnEntity()`, and command execution are connected to the current overworld host.
- Block reads and writes use the authoritative `GameplayWorld`; writes are broadcast to connected clients.
- Entity spawning, damage, removal, health reads, and entity/player tags use `EntityRuntime` and `GameplayRuntime`.
- Behavior-entity component snapshots, active component groups, declared properties (including reset-to-definition-default), declared entity-event dispatch, and entity/player dynamic properties are connected to `EntityInstance` / `EntityRuntime` / live player sessions. Entity dynamic properties support bulk writes and byte-count inspection.
- Player health, teleport, inventory reads/writes, add/remove item, tag operations and player-scoped dynamic properties are connected to the live player session. Player dynamic properties are shared consistently between Player objects and Entity views and use persistent player metadata.
- `Vector3` math helpers, `Direction`, `GameMode`, and `EquipmentSlot` constants are exposed.
- Entity queries support type, name, family, tag, excluded family/tag/type/name, namespace, location, distance, cuboid volume, closest/farthest, result limit, behavior-property comparisons and scoreboard score ranges.
- World, player and entity dynamic-property values are stored in authoritative world metadata v11 and survive world-file reloads; supported values are strings, finite numbers, booleans and Vector3 values. Generic `GameplayRuntime.EntityState` records and behavior-pack `EntityActor` snapshots are serialized with stable UUIDs. Behavior-pack snapshots preserve identifier, position, health, tags, dynamic properties, numeric component overrides and active effects; known definitions are restored at startup, while snapshots with temporarily unavailable definitions are retained for a later restart.
- `@minecraft/server-ui` now provides action, message and custom form builders (`ActionFormData`, `MessageFormData`, `ModalFormData`) with Promise-based responses routed through Bedrock modal-form packets.  - `ActionFormData` supports title/body, buttons with resource-pack icon paths or image descriptors, headers, labels and dividers.
  - `MessageFormData` supports title/body and both button captions.
  - `ModalFormData` supports text fields, toggles, dropdowns, sliders, headers, labels, dividers and submit-button text. Stable option objects (`defaultValue`, `defaultValueIndex`, `valueStep`, `tooltip`) are parsed for controls; legacy positional values remain accepted for compatibility.
  - Form results resolve `show(player)` Promises from the matching Bedrock response packet; cancellation resolves with `canceled: true`. `FormCancelationReason` exports `UserBusy` and `UserClosed`; the current transport can distinguish a closed form response but cannot yet reliably report the busy reason.
- `Dimension.spawnParticle` broadcasts protocol-2259 particle packets. `MolangVariableMap` supports typed float, vector and RGB/RGBA color values. `Dimension.spawnXp` emits a protocol experience-orb packet with a validated integer amount. `Dimension.playSound`, `stopSound` and `stopAllSounds` broadcast protocol sound packets.
- Scoreboard objectives, participant identities, scores and display-slot assignments are stored in authoritative world metadata v7. Typed entity dynamic properties and live gameplay entity actor records are stored by stable UUID in world metadata v9; restored actors retain their UUID, type, position, rotation and health.

## World clocks (2.11.0)

- `system.beforeEvents.startup` exposes `event.worldClockRegistry.registerClock()` for named clocks and initial markers.
- `world.getClock()` returns named clocks with live `time`, `isPaused`, `timeMarkers`, `addTimeMarker`, `removeTimeMarker`, `set`, `skipTo`, and `rewindTo` operations.
- Clock time advances on server ticks; pause/resume, time modification and marker events are exposed through `world.afterEvents`. `world.beforeEvents.worldClockOnRestart` can cancel a rollover or choose its new time.
- The Overworld clock is initialized as `minecraft:overworld` and drives the existing world time/day APIs. Clock `time` and `isPaused` state are persisted in world metadata v5 and restored when the clock is registered at startup; time markers are runtime-only and must be registered again each startup. Saved clocks omitted from startup registration are pruned.

## Current implemented surface

| API | Current behavior |
|---|---|
| `world` | Player enumeration, broadcast, dimension lookup, persistent typed dynamic properties and byte count, scoreboard, world clocks, absolute/day/time counters, before/after event signal containers |
| `Dimension` | Identifier, player/entity queries, block reads and vertical searches (`getBlockAbove`, `getBlockBelow`, `getTopmostBlock`), height-range metadata, loaded-chunk checks, sky/total light queries, entity spawning, command execution, `createExplosion`, `getBiome`, `getBiomeTypes`, `getWeather` and `setWeather`. Biome queries expose registry-backed IDs, climate and tags; weather state persists and expires by server ticks. Overworld, Nether and End have separate persistent world files, block reads/writes, containers, sounds and particles, dimension-specific build heights, plus basic Nether netherrack/bedrock and End end-stone/island terrain; full dimension-specific entity simulation and biome-driven generation remain incomplete |
| `Block` | Type, location, air/solid flags, state-aware permutation, identifier/state matching, block tags, type/permutation mutation, `hasComponent`, `getComponent` and `getComponents`; inventory components are available on chests, trapped chests, barrels, hoppers, dispensers, droppers, furnaces, blast furnaces, smokers and brewing stands |
| `BlockPermutation` | Palette-backed `resolve`, `getAllStates`, `getState`, `getTags`, `matches` and validated `withState`; block writes resolve to real Bedrock palette runtime IDs |
| `Entity` | Identifier, type, dimension, location, health and supported data-driven components including mutable health/movement, A* navigation and timed status effects, component groups, declared property get/set/reset, declared event dispatch, dynamic property get/set/bulk-set/list/clear/byte-count, scoreboard identity, AABB geometry, standing-block queries, query matching, damage, kill, teleport, tag operations, velocity queries, collision-aware impulse integration and velocity clearing |
| `Player` | Identifier, name, location, message/command, health, teleport, inventory, tag operations, player-scoped dynamic property read/write/list/clear and byte-count APIs, cancellable chat-send events |
| `Container` | 36-slot player inventory plus block containers (27 chest/barrel, 5 hopper/brewing stand, 9 dispenser/dropper, 3 furnace variants); slot reads/writes, add/remove/contains and empty-slot counts. Block container contents persist in world metadata v10. ItemStack snapshots expose validated mutable amount and damage, cloning, stackability/empty/valid flags and type/damage matching; registered custom item component metadata is queryable, and custom items with registered max damage expose mutable `minecraft:durability` |
| `Vector3` | create, add, subtract, scale, floor, ceil, round, magnitude, distance and normalize |
| `system` | Tick counter and bounded scheduled callbacks |
| World after-events | Player join/leave, player block break/place, hotbar selection, player spawn, entity spawn/death/removal/hurt/damage, item drop/pickup event subscriptions; gameplay events are forwarded from the authoritative gameplay runtime |
| World before-events | Cancellable entity hurt, player break/place block and player leave events are connected to gameplay validation. Chat-send is wired to the authenticated Bedrock ChatPacket path: before-event cancellation prevents broadcast, and accepted messages are delivered to afterEvents.chatSend. |
| `TicksPerSecond`, `TicksPerDay`, `MoonPhaseCount`, HUD count constants | Exported constants |

The entity query adapter now reads live players and behavior entities and supports common type/name/family/tag/distance/limit filters. It does not yet implement every official query option (including score filters and volume filtering).

## Not implemented / not yet at parity

This is the explicit remaining work, not an implied claim of support:

- Complete `@minecraft/server` 2.11.0 class, enum, type and method surface.
- Complete `@minecraft/server` 2.11.0 class, enum, type and method surface remains outstanding; the current list is a connected subset.
- Complete component class parity and mutable component operations; current behavior-entity components are snapshots from the active Behavior Pack component data. Effects, full attribute mutation, equipment, navigation and full damage source parity remain outstanding.
- Remaining block component classes and block utilities beyond the supported inventory component, plus full slot rules, item metadata/NBT, and transactional block-container validation. Weather client-packet synchronization and weather-driven world effects, biome-driven terrain generation and advanced height APIs remain outstanding. Structure snapshots save/place block volumes with rotation and mirroring, but block-entity NBT, entities, integrity/seed options and full feature generation remain outstanding. Explosion simulation uses radial block resistance and knockback; fire propagation, blast occlusion, loot/drop rules and full Bedrock physics remain outstanding. Block raycasts, entity raycasts and particle emission are already implemented.
- Nether and End world adapters; current live world storage is the Overworld only.
- Generic `GameplayRuntime.EntityState` records and behavior-pack `EntityActor` snapshots are persisted by UUID in world metadata v11. Equipment, riding relationships, full component state and actor-specific NBT still need dedicated serialization.
- Container semantics still need complete Bedrock slot rules, item metadata/NBT, item components and transactional slot validation. The current ItemStack surface is a partial inventory value model, not full Bedrock ItemStack parity.
- Complete world/system events, cancellable before-events and correct event payload object wrappers. Entity data-driven event dispatch is connected, but the full official event catalog and every payload class are not yet implemented.

- `@minecraft/server-admin`, `@minecraft/server-net`, `@minecraft/server-gametest`, `@minecraft/server-editor`, and peer modules.
- Full ECMAScript module semantics: live bindings, complete circular-initialization behavior, re-exports, package resolution and source-map support.
- Official API conformance tests against the exact 1.26.70 type definitions and behavior pack fixtures.

A method is considered implemented only when it is connected to authoritative server state and covered by tests. A placeholder that returns success is not considered implementation.
