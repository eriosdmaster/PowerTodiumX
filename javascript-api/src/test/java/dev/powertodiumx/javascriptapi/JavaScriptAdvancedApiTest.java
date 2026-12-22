package dev.powertodiumx.javascriptapi;

import dev.powertodiumx.entity.Vector3;
import dev.powertodiumx.events.EventBus;
import dev.powertodiumx.events.EventPriority;
import dev.powertodiumx.forms.CustomFormResponse;
import dev.powertodiumx.forms.DropdownValue;
import dev.powertodiumx.forms.Form;
import dev.powertodiumx.forms.FormManager;
import dev.powertodiumx.forms.FormSender;
import dev.powertodiumx.forms.ModalFormResponse;
import dev.powertodiumx.forms.SimpleFormResponse;
import dev.powertodiumx.forms.SliderValue;
import dev.powertodiumx.forms.TextValue;
import dev.powertodiumx.forms.ToggleValue;
import dev.powertodiumx.inventory.Inventory;
import dev.powertodiumx.item.Item;
import dev.powertodiumx.player.GameMode;
import dev.powertodiumx.player.Player;
import dev.powertodiumx.player.PlayerRegistry;
import dev.powertodiumx.scheduler.ServerScheduler;
import dev.powertodiumx.world.BlockPos;
import dev.powertodiumx.world.Chunk;
import dev.powertodiumx.world.ChunkPos;
import dev.powertodiumx.world.Dimension;
import dev.powertodiumx.world.World;
import dev.powertodiumx.world.WorldBorder;
import dev.powertodiumx.world.WorldManager;
import dev.powertodiumx.world.WorldSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JavaScriptAdvancedApiTest {
    @TempDir
    Path temp;

    @Test
    void bridgesItemsInventoriesPlayersAndTaskCancellation() throws Exception {
        UUID playerId = UUID.randomUUID();
        Path packs = temp.resolve("advanced-packs");
        createPack(packs.resolve("advanced"), "advanced-uuid", """
                const {world, system, ItemStack} = require('@minecraft/server');
                const player = world.getPlayer('%s');
                if (!player) throw new Error('player missing');
                player.teleport({x: 5, y: 65, z: 5});
                player.setGameMode('creative');
                const inventory = player.getComponent('minecraft:inventory');
                const stack = new ItemStack('minecraft:stone', 2);
                stack.enchantments['sharpness'] = 2;
                inventory.setItem(0, stack);
                const additional = new ItemStack('minecraft:stone', 64);
                additional.enchantments['sharpness'] = 2;
                if (inventory.addItem(additional) !== null) throw new Error('inventory overflow');
                if (inventory.getItem(0).amount !== 64) throw new Error('merge failed');
                if (inventory.getItem(1).amount !== 2) throw new Error('overflow slot failed');
                if (inventory.getItem(1).getEnchantmentLevel('sharpness') !== 2) throw new Error('enchantments lost');
                if (!inventory.removeItem(1)) throw new Error('remove failed');
                const task = system.run(() => {
                    world.getDimension('overworld').setBlock({x: 9, y: 64, z: 9}, {typeId: 'minecraft:dirt'});
                }, 1);
                if (!system.clearRun(task)) throw new Error('cancel failed');
                if (system.clearRun(task)) throw new Error('duplicate cancel succeeded');
                """.formatted(playerId));

        Fixture fixture = new Fixture(packs, playerId);
        fixture.manager.getItemRegistry().register(new Item("minecraft:stone", 64, 0, Map.of()));
        try (fixture.scheduler; fixture.manager) {
            fixture.manager.loadAll();
            Player player = fixture.players.require(playerId);
            assertEquals(new Vector3(5, 65, 5), player.position());
            assertEquals(GameMode.CREATIVE, player.gameMode());
            assertEquals(64, player.inventory().getItem(0).orElseThrow().count());
            assertEquals(2, player.inventory().getItem(0).orElseThrow().getEnchantmentLevel("sharpness").orElseThrow());
            assertTrue(player.inventory().getItem(1).isEmpty());
            Thread.sleep(150);
            assertTrue(fixture.world.getBlock(new BlockPos(9, 64, 9)).isEmpty());
        }
    }

    @Test
    void bridgesFormsAndPromiseResponses() throws Exception {
        UUID playerId = UUID.randomUUID();
        Path packs = temp.resolve("form-packs");
        createPack(packs.resolve("forms"), "forms-uuid", """
                const {world} = require('@minecraft/server');
                const {ActionFormData, MessageFormData, ModalFormData} = require('@minecraft/server-ui');
                const player = world.getPlayer('%s');
                player.showForm(new ActionFormData().title('Action').body('Choose').button('OK'))
                    .then(response => {
                        if (response !== 0) throw new Error('action response failed');
                        world.getDimension('overworld').setBlock({x: 1, y: 64, z: 1}, {typeId: 'minecraft:stone'});
                    });
                player.showForm(new MessageFormData().title('Message').content('Continue?')
                    .button1('Yes').button2('No')).then(response => {
                        if (response !== true) throw new Error('message response failed');
                        world.getDimension('overworld').setBlock({x: 2, y: 64, z: 2}, {typeId: 'minecraft:stone'});
                    });
                const modal = new ModalFormData().title('Modal');
                modal.textField('Name', 'Type', 'Alex');
                modal.dropdown('Mode', ['a', 'b'], 1);
                modal.slider('Level', 0, 10, 1, 5);
                modal.toggle('Enabled', true);
                player.showForm(modal).then(values => {
                    if (values[0] !== 'Bob' || values[1] !== 1 || values[2] !== 6 || values[3] !== false) {
                        throw new Error('modal response failed');
                    }
                    world.getDimension('overworld').setBlock({x: 3, y: 64, z: 3}, {typeId: 'minecraft:stone'});
                });
                """.formatted(playerId));

        Fixture fixture = new Fixture(packs, playerId);
        List<Map<String, Object>> sent = new CopyOnWriteArrayList<>();
        try (fixture.scheduler; fixture.manager;
             AutoCloseable registration = fixture.events.register(JavaScriptEvent.class, EventPriority.NORMAL,
                     event -> {
                         if (event.name().equals("form.send")) sent.add(event.data());
                     })) {
            fixture.manager.loadAll();
            assertEquals(3, sent.size());
            for (Map<String, Object> data : sent) {
                String formId = (String) data.get("formId");
                Map<?, ?> definition = (Map<?, ?>) data.get("form");
                String kind = (String) definition.get("kind");
                switch (kind) {
                    case "action" -> fixture.manager.getFormManager().submit(formId,
                            new SimpleFormResponse(OptionalInt.of(0)));
                    case "message" -> fixture.manager.getFormManager().submit(formId,
                            new ModalFormResponse(ModalFormResponse.Decision.CONFIRMED));
                    case "modal" -> fixture.manager.getFormManager().submit(formId, new CustomFormResponse(List.of(
                            new TextValue("Bob"), new DropdownValue(1), new SliderValue(6), new ToggleValue(false))));
                    default -> throw new AssertionError("Unexpected form kind");
                }
            }
            assertEquals(0, fixture.manager.getFormManager().pendingCount());
            assertEquals("minecraft:stone", fixture.world.getBlock(new BlockPos(1, 64, 1)).orElseThrow().id());
            assertEquals("minecraft:stone", fixture.world.getBlock(new BlockPos(2, 64, 2)).orElseThrow().id());
            assertEquals("minecraft:stone", fixture.world.getBlock(new BlockPos(3, 64, 3)).orElseThrow().id());
        }
    }

    @Test
    void delegatesFormsToSharedManagerAndSenderProvider() throws Exception {
        UUID playerId = UUID.randomUUID();
        Path packs = temp.resolve("shared-form-packs");
        createPack(packs.resolve("shared"), "shared-uuid", """
                const {world} = require('@minecraft/server');
                const {ActionFormData} = require('@minecraft/server-ui');
                const player = world.getPlayer('%s');
                player.showForm(new ActionFormData().title('Shared').body('Body').button('OK'))
                    .then(response => {
                        if (response !== 0) throw new Error('shared form response failed');
                        world.getDimension('overworld').setBlock({x: 7, y: 64, z: 7}, {typeId: 'minecraft:stone'});
                    });
                """.formatted(playerId));

        Fixture fixture = new Fixture(packs, playerId);
        FormManager shared = new FormManager((sender, form, response) -> { });
        List<String> provided = new CopyOnWriteArrayList<>();
        List<String> formEvents = new CopyOnWriteArrayList<>();
        FormSender networkSender = new FormSender() {
            @Override
            public String getName() {
                return "network";
            }

            @Override
            public void sendForm(String formId, Form form) {
                provided.add(formId + ":" + form.getClass().getSimpleName());
            }
        };
        try (fixture.scheduler; fixture.manager;
             AutoCloseable registration = fixture.events.register(JavaScriptEvent.class, EventPriority.NORMAL,
                     event -> {
                         if (event.name().equals("form.send")) formEvents.add(event.name());
                     })) {
            fixture.manager.setFormManager(shared);
            fixture.manager.setFormSenderProvider((id, name) -> {
                provided.add("player:" + id + ":" + name);
                return networkSender;
            });
            fixture.manager.loadAll();

            assertEquals(1, shared.pendingCount());
            assertSame(shared, fixture.manager.getFormManager());
            assertEquals(List.of("player:" + playerId + ":Alex", "1:SimpleForm"), provided);
            assertEquals(0, formEvents.size());

            shared.submit("1", new SimpleFormResponse(OptionalInt.of(0)));
            assertEquals(0, shared.pendingCount());
            assertEquals("minecraft:stone", fixture.world.getBlock(new BlockPos(7, 64, 7)).orElseThrow().id());
        }
    }

    private void createPack(Path directory, String uuid, String script) throws Exception {
        Files.createDirectories(directory.resolve("scripts"));
        Files.writeString(directory.resolve("manifest.json"), """
                {
                  "header": {"uuid": "%s", "version": [1, 0, 0]},
                  "modules": [{"type": "script", "language": "javascript", "entry": "main.js", "uuid": "%s-module", "version": [1, 0, 0]}]
                }
                """.formatted(uuid, uuid));
        Files.writeString(directory.resolve("scripts/main.js"), script);
    }

    private final class Fixture {
        private final EventBus events = new EventBus();
        private final ServerScheduler scheduler = new ServerScheduler("javascript-advanced-test");
        private final WorldManager worlds = new WorldManager();
        private final World world;
        private final PlayerRegistry players = new PlayerRegistry();
        private final JavaScriptPackManager manager;

        private Fixture(Path packs, UUID playerId) {
            world = new World("world", new WorldSettings(1, Dimension.OVERWORLD, true),
                    new BlockPos(0, 64, 0), new WorldBorder(-100, 100, -100, 100));
            worlds.createWorld(world);
            world.loadChunk(new ChunkPos(0, 0), (pos, settings) -> new Chunk(pos));
            players.register(new Player(playerId, "Alex", GameMode.SURVIVAL, Vector3.ZERO, new Inventory(36)));
            manager = new JavaScriptPackManager(packs, events, players, worlds, scheduler);
        }
    }
}
