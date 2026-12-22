package dev.powertodiumx.phpruntime;

import dev.powertodiumx.command.CommandDispatcher;
import dev.powertodiumx.events.EventBus;
import dev.powertodiumx.player.PlayerRegistry;
import dev.powertodiumx.scheduler.ServerScheduler;
import dev.powertodiumx.scoreboard.Scoreboard;
import dev.powertodiumx.scoreboard.ScoreEntry;
import dev.powertodiumx.storage.InMemoryKeyValueStore;
import dev.powertodiumx.world.WorldManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhpScoreboardBridgeTest {
    @TempDir
    Path temp;

    @Test
    void bridgesScoreboardOperationsAndCleansObjectivesOnUnload() throws Exception {
        Path root = temp.resolve("plugins");
        Path plugin = root.resolve("scores");
        Files.createDirectories(plugin);
        Files.writeString(plugin.resolve("plugin.json"), """
                {
                  "name": "scores",
                  "version": "1.0.0",
                  "api": "1.0",
                  "main": "main.php"
                }
                """);
        Files.writeString(plugin.resolve("main.php"), """
                <?php
                return new class extends \\todium\\PluginBase {
                    public function onEnable(): void {
                        $server = $this->getServer();
                        $server->registerScoreboardObjective('kills', 'Kills', 'dummy', 'descending');
                        $server->registerScoreboardObjective('deaths', 'Deaths');
                        $server->setScore('Alice', 'kills', 10);
                        $server->setScore('Bob', 'kills', 20);
                        $server->setScore('Carol', 'kills', 10);
                        $server->setScore('Alice', 'deaths', 1);
                        $server->clearScores('deaths');
                        $server->registerScoreboardObjective('temporary', 'Temporary');
                        $server->setConfig('unregistered', $server->unregisterScoreboardObjective('temporary') ? 'yes' : 'no');
                        $server->setConfig('removed', $server->removeScore('Carol', 'kills') ? 'yes' : 'no');
                        $server->setConfig('alice', (string) $server->getScore('Alice', 'kills'));
                        $server->setConfig('missing', $server->getScore('Nobody', 'kills') === null ? 'null' : 'set');
                        $scores = $server->getScores('kills');
                        $server->setConfig('scores', implode(',', array_map(function ($entry) {
                            return $entry['scoreHolder'] . ':' . $entry['score'];
                        }, $scores)));
                        $objectives = $server->getScoreboardObjectives();
                        $server->setConfig('objectives', implode(',', array_map(function ($objective) {
                            return $objective['name'];
                        }, $objectives)));
                    }
                };
                """);

        Scoreboard scoreboard = new Scoreboard();
        InMemoryKeyValueStore storage = new InMemoryKeyValueStore();
        try (ServerScheduler scheduler = new ServerScheduler("php-scoreboard-test");
             PhpPluginManager manager = new PhpPluginManager(root, PhpRuntime.defaultExecutable(),
                     new CommandDispatcher(), new EventBus(), new PlayerRegistry(), new WorldManager(), storage,
                     scheduler, scoreboard)) {
            manager.loadAll();

            assertEquals(List.of("Bob", "Alice"), scoreboard.getScores("kills").stream()
                    .map(ScoreEntry::scoreHolder).toList());
            assertEquals(OptionalInt.of(10), scoreboard.getScore("Alice", "kills"));
            assertTrue(scoreboard.getScores("deaths").isEmpty());
            assertTrue(scoreboard.getObjective("temporary").isEmpty());
            assertEquals("Bob:20,Alice:10", storage.get("scores").orElseThrow());
            assertEquals("deaths,kills", storage.get("objectives").orElseThrow());
            assertEquals("10", storage.get("alice").orElseThrow());
            assertEquals("null", storage.get("missing").orElseThrow());
            assertEquals("yes", storage.get("removed").orElseThrow());
            assertEquals("yes", storage.get("unregistered").orElseThrow());

            manager.unload("scores");
            assertTrue(scoreboard.getObjectives().isEmpty());
        }
    }
}
