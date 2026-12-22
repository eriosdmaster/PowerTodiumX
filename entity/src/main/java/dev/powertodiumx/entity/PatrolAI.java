package dev.powertodiumx.entity;

import dev.powertodiumx.utilities.Preconditions;

import java.util.List;

public final class PatrolAI implements EntityAI {
    private final List<Vector3> waypoints;
    private final double speed;
    private int currentWaypointIndex;

    public PatrolAI(List<Vector3> waypoints, double speed) {
        this.waypoints = List.copyOf(Preconditions.requireNonNull(waypoints, "waypoints"));
        if (this.waypoints.isEmpty()) {
            throw new IllegalArgumentException("waypoints must not be empty");
        }
        if (speed <= 0) {
            throw new IllegalArgumentException("speed must be positive");
        }
        this.speed = speed;
    }

    @Override
    public void tick(Entity entity) {
        Preconditions.requireNonNull(entity, "entity");
        Vector3 target = waypoints.get(currentWaypointIndex);
        new MoveTowardsTargetAI(target, speed).tick(entity);
        if (distance(entity.getPosition(), target) < 0.0001) {
            currentWaypointIndex = (currentWaypointIndex + 1) % waypoints.size();
        }
    }

    public int getCurrentWaypointIndex() {
        return currentWaypointIndex;
    }

    private static double distance(Vector3 first, Vector3 second) {
        double dx = first.x() - second.x();
        double dy = first.y() - second.y();
        double dz = first.z() - second.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
