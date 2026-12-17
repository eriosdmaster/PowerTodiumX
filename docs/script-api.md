# JavaScript Script API compatibility

PowerTodiumX targets Bedrock 1.26.70 / protocol 2259. The official stable Script API reference for the 1.26.70 line documents `@minecraft/server` 2.11.0. This repository uses that version as the compatibility target; it does **not** claim complete API parity yet.

Reference: [Microsoft Learn — @minecraft/server](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/minecraft-server?view=minecraft-bedrock-stable).

## Runtime

- Rhino ES6 executes behavior-pack JavaScript entry points in a restricted scope.
- Java host classes are not exposed to scripts.
- Supports named imports and namespace imports from `@minecraft/server` in single-line ES module import statements.
- Supports `console.log/warn/error`.
- `system.run`, `system.runTimeout`, `system.runInterval`, `system.clearRun`, and `system.currentTick` use the server tick scheduler.
- `world.getPlayers()`, `world.getAllPlayers()`, `world.sendMessage()`, and `world.getDimension()` are connected to the live player/command host.
- Dimension command execution is routed to the server command dispatcher.
- World dynamic properties currently live only for the lifetime of the script runtime; they are not persisted to world storage.

## Current implemented surface

| API | Current behavior |
|---|---|
| `world` | Player enumeration, broadcast, dimension lookup, runtime-local dynamic properties, absolute/day/time counters, before/after event signal containers |
| `Dimension` | Identifier, player queries, command execution |
| `Player` | Identifier, name, type id, message delivery, command execution |
| `system` | Tick counter and bounded scheduled callbacks |
| World after-events | Player spawn, entity spawn/death/removal/hurt, item drop/pickup event subscriptions |
| World before-events | Chat-send signal registration; live chat interception is not wired yet |
| `TicksPerSecond`, `TicksPerDay`, `MoonPhaseCount`, HUD count constants | Exported constants |

The query adapter currently filters the online player list by player name, player type and result limit. It does not yet query arbitrary entities, tags, location, distance, families or component state.

## Not implemented / not yet at parity

This is the explicit remaining work, not an implied claim of support:

- Complete `@minecraft/server` 2.11.0 class, enum, type and method surface.
- Live entity query and mutation, components, properties, effects, attributes, equipment, navigation, damage sources and lifecycle parity.
- Block, permutation, container, inventory, item stack, item component and structure APIs.
- Full dimension operations (block reads/writes, entity spawning, particles, explosions, weather, biome and height APIs).
- Complete world/system events, cancellable before-events and correct event payload object wrappers.
- Persistent, typed dynamic properties and property definitions.
- `@minecraft/server-ui`, `@minecraft/server-admin`, `@minecraft/server-net`, `@minecraft/server-gametest`, `@minecraft/server-editor`, and peer modules.
- Full ECMAScript module resolution, multi-file imports/exports and source-map support.
- Official API conformance tests against the exact 1.26.70 type definitions and behavior pack fixtures.

A method is considered implemented only when it is connected to authoritative server state and covered by tests. A placeholder that returns success is not considered implementation.
