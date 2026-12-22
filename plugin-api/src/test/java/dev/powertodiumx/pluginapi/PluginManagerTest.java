package dev.powertodiumx.pluginapi;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginManagerTest {
    @Test
    void managesPluginLifecycle() {
        PluginManager manager = new PluginManager();
        TestPlugin plugin = new TestPlugin("test");
        manager.register(plugin);

        manager.enable("test");
        manager.enable("test");

        assertEquals(1, plugin.enables);
        assertEquals(Set.of("test"), manager.getEnabledPlugins());

        manager.disable("test");

        assertEquals(1, plugin.disables);
        assertTrue(manager.getEnabledPlugins().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> manager.register(plugin));
        assertThrows(IllegalArgumentException.class, () -> manager.enable("missing"));
        assertFalse(manager.unregister("missing"));
    }

    private static final class TestPlugin implements Plugin {
        private final String name;
        private int enables;
        private int disables;

        private TestPlugin(String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public void onEnable() {
            enables++;
        }

        @Override
        public void onDisable() {
            disables++;
        }
    }
}
