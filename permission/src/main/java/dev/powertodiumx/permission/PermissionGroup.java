package dev.powertodiumx.permission;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Set;

public record PermissionGroup(String name, String parent, Set<String> permissions) {
    public PermissionGroup {
        Preconditions.requireNotBlank(name, "name");
        if (parent != null) {
            Preconditions.requireNotBlank(parent, "parent");
        }
        Preconditions.requireNonNull(permissions, "permissions");
        permissions = Set.copyOf(permissions);
    }

    public PermissionGroup(String name, Set<String> permissions) {
        this(name, null, permissions);
    }
}
