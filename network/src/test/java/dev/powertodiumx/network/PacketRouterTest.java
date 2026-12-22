package dev.powertodiumx.network;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacketRouterTest {
    @Test
    void routesPacketsToHandlers() {
        PacketRouter router = new PacketRouter();
        AtomicInteger value = new AtomicInteger();
        router.register(1, reader -> value.set(reader.readByte()));

        router.route(1, new PacketReader(new byte[]{42}));

        assertEquals(42, value.get());
        assertThrows(IllegalArgumentException.class, () -> router.route(2, new PacketReader(new byte[0])));
        assertTrue(router.unregister(1));
        assertEquals(0, router.size());
    }
}
