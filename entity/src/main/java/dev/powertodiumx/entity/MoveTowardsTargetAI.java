package dev.powertodiumx.entity;

import dev.powertodiumx.utilities.Preconditions;

public final class MoveTowardsTargetAI implements EntityAI {
    private final Vector3 target;
    private final double speed;

    public MoveTowardsTargetAI(Vector3 target, double speed) {
        this.target = Preconditions.requireNonNull(target, "target");
        if (speed <= 0) {
            throw new IllegalArgumentException("speed must be positive");
        }
        this.speed = speed;
    }

    @Override
    public void tick(Entity entity) {
        Preconditions.requireNonNull(entity, "entity");
        Vector3 position = entity.getPosition();
        double dx = target.x() - position.x();
        double dy = target.y() - position.y();
        double dz = target.z() - position.z();
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance == 0) {
            return;
        }
        double step = Math.min(speed, distance);
        entity.move(new Vector3(dx / distance * step, dy / distance * step, dz / distance * step));
    }

    public Vector3 getTarget() {
        return target;
    }

    public double getSpeed() {
        return speed;
    }
}
