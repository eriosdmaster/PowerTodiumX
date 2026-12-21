package dev.powertodiumx.permission;

import dev.powertodiumx.utilities.Preconditions;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class PermissionManager {
    private final Map<String, PermissionGroup> groups = new ConcurrentHashMap<>();

    public void register(PermissionGroup group) {
        Preconditions.requireNonNull(group, "group");
        groups.put(group.name(), group);
    }

    public PermissionSubject subject(Set<String> groups, Set<String> directPermissions) {
        Preconditions.requireNonNull(groups, "groups");
        Preconditions.requireNonNull(directPermissions, "directPermissions");
        Set<String> groupNames = Set.copyOf(groups);
        Set<String> direct = Set.copyOf(directPermissions);
        groupNames.forEach(this::requireGroup);
        return permission -> hasPermission(groupNames, direct, permission);
    }

    public boolean hasPermission(Set<String> groupNames, Set<String> directPermissions, String permission) {
        Preconditions.requireNonNull(groupNames, "groupNames");
        Preconditions.requireNonNull(directPermissions, "directPermissions");
        Preconditions.requireNotBlank(permission, "permission");
        if (directPermissions.contains(permission) || directPermissions.contains("*")) {
            return true;
        }
        for (String groupName : groupNames) {
            if (hasGroupPermission(groupName, permission, new HashSet<>())) {
                return true;
            }
        }
        return false;
    }

    private boolean hasGroupPermission(String groupName, String permission, Set<String> visiting) {
        PermissionGroup group = requireGroup(groupName);
        if (!visiting.add(groupName)) {
            throw new IllegalStateException("Permission group cycle detected at " + groupName);
        }
        try {
            if (group.permissions().contains(permission) || group.permissions().contains("*")) {
                return true;
            }
            return group.parent() != null && hasGroupPermission(group.parent(), permission, visiting);
        } finally {
            visiting.remove(groupName);
        }
    }

    private PermissionGroup requireGroup(String name) {
        PermissionGroup group = groups.get(name);
        if (group == null) {
            throw new IllegalArgumentException("Unknown permission group: " + name);
        }
        return group;
    }
}
