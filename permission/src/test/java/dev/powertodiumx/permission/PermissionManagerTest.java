package dev.powertodiumx.permission;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PermissionManagerTest {
    @Test
    void resolvesInheritedGroupPermissions() {
        PermissionManager manager = new PermissionManager();
        manager.register(new PermissionGroup("base", Set.of("world.edit")));
        manager.register(new PermissionGroup("builder", "base", Set.of("world.spawn")));
        PermissionSubject subject = manager.subject(Set.of("builder"), Set.of());

        assertTrue(subject.hasPermission("world.edit"));
        assertTrue(subject.hasPermission("world.spawn"));
        assertFalse(subject.hasPermission("world.delete"));
    }

    @Test
    void acceptsDirectWildcardPermission() {
        PermissionManager manager = new PermissionManager();
        PermissionSubject subject = manager.subject(Set.of(), Set.of("*"));

        assertTrue(subject.hasPermission("any.permission"));
    }

    @Test
    void rejectsUnknownGroup() {
        PermissionManager manager = new PermissionManager();

        assertThrows(IllegalArgumentException.class, () -> manager.subject(Set.of("missing"), Set.of()));
    }

    @Test
    void detectsGroupCycle() {
        PermissionManager manager = new PermissionManager();
        manager.register(new PermissionGroup("a", "b", Set.of()));
        manager.register(new PermissionGroup("b", "a", Set.of()));
        PermissionSubject subject = manager.subject(Set.of("a"), Set.of());

        assertThrows(IllegalStateException.class, () -> subject.hasPermission("world.edit"));
    }
}
