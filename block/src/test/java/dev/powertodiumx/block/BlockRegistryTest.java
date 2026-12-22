package dev.powertodiumx.block;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockRegistryTest {
    @Test
    void registersAndRetrievesBlocks() {
        BlockRegistry registry = new BlockRegistry();
        Block block = new Block("minecraft:stone");

        registry.register(block);

        assertEquals(Optional.of(block), registry.get("minecraft:stone"));
        assertEquals(block, registry.require("minecraft:stone"));
        assertEquals(Set.of("minecraft:stone"), registry.ids());
        assertEquals(1, registry.size());
        assertThrows(IllegalArgumentException.class, () -> registry.register(block));
    }

    @Test
    void unregistersBlock() {
        BlockRegistry registry = new BlockRegistry();
        registry.register(new Block("minecraft:stone"));

        assertTrue(registry.unregister("minecraft:stone"));
        assertTrue(registry.get("minecraft:stone").isEmpty());
        assertEquals(0, registry.size());
    }

    @Test
    void requireRejectsUnknownBlock() {
        BlockRegistry registry = new BlockRegistry();

        assertThrows(IllegalArgumentException.class, () -> registry.require("missing"));
    }

    @Test
    void blockStatesAndPropertiesAreImmutable() {
        Block block = new Block("custom:block");

        Block updated = block.withState("facing", "north").withProperty("owner", "test");

        assertTrue(block.states().isEmpty());
        assertTrue(block.properties().isEmpty());
        assertEquals(Optional.of("north"), updated.getState("facing"));
        assertEquals(Optional.of("test"), updated.getProperty("owner"));
        assertThrows(IllegalArgumentException.class, () -> block.withState(" ", "value"));
    }

    @Test
    void rejectsBlankId() {
        assertThrows(IllegalArgumentException.class, () -> new Block(" "));
    }
}
