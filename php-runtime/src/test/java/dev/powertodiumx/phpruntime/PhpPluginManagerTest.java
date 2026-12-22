package dev.powertodiumx.phpruntime;

import dev.powertodiumx.command.CommandDispatcher;
import dev.powertodiumx.command.CommandSender;
import dev.powertodiumx.events.EventBus;
import dev.powertodiumx.player.PlayerRegistry;
import dev.powertodiumx.scheduler.ServerScheduler;
import dev.powertodiumx.storage.InMemoryKeyValueStore;
import dev.powertodiumx.world.WorldManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhpPluginManagerTest {
    @TempDir
    Path temp;

    @Test
    void loadsPhpPluginAndBridgesJavaServices() throws Exception {
        Path root = temp.resolve("plugins");
        Path plugin = root.resolve("demo");
        Files.createDirectories(plugin);
        Files.writeString(plugin.resolve("plugin.json"), """
                {
                  "name": "demo",
                  "version": "1.0.0",
                  "api": "1.0",
                  "main": "main.php"
                }
                """);
        Files.writeString(plugin.resolve("main.php"), """
                <?php
                return new class extends \\todium\\PluginBase {
                    public function onEnable(): void {
                        $this->getServer()->registerCommand('hello', function ($sender, $arguments) {
                            $sender->sendMessage('from-php');
                            return 'Hello ' . $arguments;
                        }, ['hi']);
                        $this->getServer()->registerCommand('status', function () {
                            return count($this->getServer()->getWorlds()) . ':' . count($this->getServer()->getPlayers())
                                . ':' . ($this->getServer()->getPlayer('missing') === null ? 'null' : 'set')
                                . ':' . ($this->getServer()->getWorld('missing') === null ? 'null' : 'set');
                        });
                        $this->getServer()->on('test.event', function ($data) {
                            $this->getServer()->setConfig('event', $data['value']);
                        });
                        $this->getServer()->schedule(0, function () {
                            $this->getServer()->setConfig('scheduled', 'yes');
                        });
                    }
                    public function onDisable(): void {
                        $this->getServer()->setConfig('disabled', 'yes');
                    }
                };
                """);

        CommandDispatcher commands = new CommandDispatcher();
        EventBus events = new EventBus();
        InMemoryKeyValueStore storage = new InMemoryKeyValueStore();
        try (ServerScheduler scheduler = new ServerScheduler("php-plugin-test");
             PhpPluginManager manager = new PhpPluginManager(root, PhpRuntime.defaultExecutable(), commands, events,
                     new PlayerRegistry(), new WorldManager(), storage, scheduler)) {
            manager.loadAll();
            assertEquals(List.of("demo"), manager.getLoadedPlugins());
            TestSender sender = new TestSender();
            assertTrue(manager.dispatch(sender, "hello world"));
            assertEquals(List.of("from-php", "Hello world"), sender.messages);
            assertTrue(manager.dispatch(sender, "status"), sender.messages.toString());
            assertEquals("0:0:null:null", sender.messages.get(2));

            manager.publishEvent("test.event", Map.of("value", "works"));
            assertEquals("works", storage.get("event").orElseThrow());
            awaitValue(storage, "scheduled", "yes");
        }
        assertEquals("yes", storage.get("disabled").orElseThrow());
        assertTrue(commands.getCommandNames().isEmpty());
    }

    private static void awaitValue(InMemoryKeyValueStore storage, String key, String expected) throws InterruptedException {
        for (int attempt = 0; attempt < 100; attempt++) {
            if (expected.equals(storage.get(key).orElse(null))) {
                return;
            }
            Thread.sleep(20);
        }
        assertEquals(expected, storage.get(key).orElse(null));
    }

    private static final class TestSender implements CommandSender {
        private final List<String> messages = new ArrayList<>();

        @Override
        public String getName() {
            return "test";
        }

        @Override
        public boolean hasPermission(String permission) {
            return Set.of("test.use").contains(permission);
        }

        @Override
        public void sendMessage(String message) {
            messages.add(message);
        }
    }
}
