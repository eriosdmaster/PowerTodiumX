# Entity component and behavior coverage

## Runtime-applied components

- `minecraft:health`, `minecraft:movement`, `minecraft:attack`, `minecraft:scale`
- `minecraft:collision_box` and `minecraft:physics` (collision footprint, gravity and collision toggles)
- `minecraft:type_family`, `minecraft:variant`, `minecraft:mark_variant`, `minecraft:skin_id`
- `minecraft:behavior.nearest_attackable_target`, `minecraft:behavior.melee_attack`,
  `minecraft:behavior.random_stroll`, `minecraft:behavior.look_at_player`

## Parsed and retained, not fully simulated

The loader preserves component JSON and applies no-op state retention for components including
can_fly, can_swim, can_climb, fire_immune, pushable, nameable, despawn, persistent, damage_sensor,
environment_sensor, interact, rideable, loot, experience_reward, timer, ageable, breathable,
equipment, equippable, leashable, inventory, behavior.float, behavior.hurt_by_target,
navigation.walk, navigation.generic and jump.static.

## Not complete

This is not full Bedrock behavior-pack parity. Component-specific event execution, sensors,
timers, breeding/aging, equipment and loot pipelines, rideable inventories, aquatic/flight
navigation, ranged combat, projectile behavior, all target filters, all damage causes, and the
long tail of vanilla/custom components still need implementations and integration tests.
