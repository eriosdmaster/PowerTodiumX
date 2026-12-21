package dev.powertodiumx.server;

import dev.powertodiumx.command.CommandSender;
import dev.powertodiumx.core.PowerTodiumServer;
import dev.powertodiumx.core.ServerState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StopCommandTest {
    @Test
    void stopCommandStopsServer() {
        PowerTodiumServer server = new PowerTodiumServer();
        server.start();
        server.getCommandDispatcher().register(new StopCommand(server));
        TestSender sender = new TestSender();

        assertTrue(server.getCommandDispatcher().dispatch(sender, "stop"));

        assertFalse(server.isRunning());
        assertEquals(ServerState.STOPPED, server.getState());
    }

    private static final class TestSender implements CommandSender {
        private final List<String> messages = new ArrayList<>();

        @Override
        public String getName() {
            return "test";
        }

        @Override
        public boolean hasPermission(String permission) {
            return true;
        }

        @Override
        public void sendMessage(String message) {
            messages.add(message);
        }
    }
}
