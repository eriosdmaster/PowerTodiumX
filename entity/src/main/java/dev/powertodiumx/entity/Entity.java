package dev.powertodiumx.entity;

import dev.powertodiumx.utilities.Preconditions;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;

public final class Entity {
    private final UUID id;
    private final EntityType type;
    private final double maxHealth;
    private final Map<String, String> metadata = new HashMap<>();
    private final Map<String, Double> attributes = new HashMap<>();
    private Vector3 position;
    private double health;
    private EntityState state = EntityState.ALIVE;

    public Entity(UUID id, EntityType type, Vector3 position, double maxHealth) {
        this.id = Preconditions.requireNonNull(id, "id");
        this.type = Preconditions.requireNonNull(type, "type");
        this.position = Preconditions.requireNonNull(position, "position");
        if (maxHealth <= 0) {
            throw new IllegalArgumentException("maxHealth must be positive");
        }
        this.maxHealth = maxHealth;
        this.health = maxHealth;
    }

    public Entity(EntitySnapshot snapshot) {
        this(snapshot.id(), snapshot.type(), snapshot.position(), snapshot.maxHealth());
        this.health = snapshot.health();
        this.state = snapshot.state();
        this.metadata.putAll(snapshot.metadata());
        this.attributes.putAll(snapshot.attributes());
    }

    public synchronized void damage(double amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("amount must not be negative");
        }
        if (state != EntityState.ALIVE) {
            return;
        }
        health = Math.max(0, health - amount);
        if (health == 0) {
            state = EntityState.DEAD;
        }
    }

    public synchronized void heal(double amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("amount must not be negative");
        }
        if (state != EntityState.ALIVE) {
            return;
        }
        health = Math.min(maxHealth, health + amount);
    }

    public synchronized void move(Vector3 delta) {
        Preconditions.requireNonNull(delta, "delta");
        if (state == EntityState.ALIVE) {
            position = position.add(delta);
        }
    }

    public synchronized void teleport(Vector3 newPosition) {
        Preconditions.requireNonNull(newPosition, "newPosition");
        if (state == EntityState.REMOVED) {
            throw new IllegalStateException("Entity is removed");
        }
        position = newPosition;
    }

    public synchronized void setMetadata(String key, String value) {
        metadata.put(Preconditions.requireNotBlank(key, "key"), Preconditions.requireNonNull(value, "value"));
    }

    public synchronized void removeMetadata(String key) {
        metadata.remove(Preconditions.requireNotBlank(key, "key"));
    }

    public synchronized Optional<String> getMetadata(String key) {
        Preconditions.requireNotBlank(key, "key");
        return Optional.ofNullable(metadata.get(key));
    }

    public synchronized Map<String, String> getMetadata() {
        return Map.copyOf(metadata);
    }

    public synchronized void setAttribute(String key, double value) {
        attributes.put(Preconditions.requireNotBlank(key, "key"), value);
    }

    public synchronized OptionalDouble getAttribute(String key) {
        Preconditions.requireNotBlank(key, "key");
        Double value = attributes.get(key);
        return value == null ? OptionalDouble.empty() : OptionalDouble.of(value);
    }

    public synchronized Map<String, Double> getAttributes() {
        return Map.copyOf(attributes);
    }

    public synchronized void remove() {
        state = EntityState.REMOVED;
    }

    public synchronized EntitySnapshot toSnapshot() {
        return new EntitySnapshot(id, type, position, health, maxHealth,
                Map.copyOf(metadata), Map.copyOf(attributes), state);
    }

    public UUID getId() {
        return id;
    }

    public EntityType getType() {
        return type;
    }

    public synchronized Vector3 getPosition() {
        return position;
    }

    public synchronized double getHealth() {
        return health;
    }

    public double getMaxHealth() {
        return maxHealth;
    }

    public synchronized EntityState getState() {
        return state;
    }
}
