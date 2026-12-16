package org.powertodium.server.plugin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class PhpPluginManagerTest {
    @TempDir Path temp;

    @Test void loadsPocketMineStylePluginDispatchesEventsCommandsAndTicks() throws Exception {
        Path plugins=temp.resolve("plugins");
        Path plugin=plugins.resolve("Hello");
        Path source=plugin.resolve("src");
        Files.createDirectories(source);
        Files.writeString(plugin.resolve("plugin.yml"), """
            name: Hello
            main: test\\sample\\Main
            version: 1.0.0
            api: 5.0.0
            commands:
              hello:
                description: greeting
                permission: hello.use
            permissions:
              hello.use:
                default: true
            """);
        Files.writeString(source.resolve("Main.php"), """
            <?php
            declare(strict_types=1);
            namespace test\\sample;
            use pocketmine\\plugin\\PluginBase;
            use pocketmine\\event\\Listener;
            use pocketmine\\event\\player\\PlayerJoinEvent;
            use pocketmine\\command\\Command;
            use pocketmine\\command\\CommandSender;
            final class Main extends PluginBase implements Listener{
                protected function onEnable(): void{
                    $this->getServer()->getPluginManager()->registerEvents($this,$this);
                }
                public function onJoin(PlayerJoinEvent $event): void{
                    $event->getPlayer()->sendMessage("welcome");
                }
                public function onCommand(CommandSender $sender,Command $command,string $label,array $args): bool{
                    $sender->sendMessage("hello command");
                    return true;
                }
            }
            """);

        try(PhpPluginManager manager=new PhpPluginManager(temp.resolve("plugin_data"))){
            assertEquals(List.of("Hello"),manager.load(plugins));
            assertTrue(manager.eventSubscriptions().containsKey("pocketmine\\event\\player\\PlayerJoinEvent"));
            manager.dispatchEvent("pocketmine\\event\\player\\PlayerJoinEvent",
                    Map.of("player",Map.of("name","Steve","type","player","op",false)));
            assertTrue(manager.dispatchCommand("hello",Map.of("name","Steve","type","player","op",false),List.of()));
            manager.tick();
        }
    }
}
