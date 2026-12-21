package dev.powertodiumx.console;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsoleTest {
    @Test
    void consoleSenderForwardsMessagesAndHasAllPermissions() {
        List<String> messages = new ArrayList<>();
        ConsoleSender sender = new ConsoleSender(messages::add);

        sender.sendMessage("hello");

        assertEquals(List.of("hello"), messages);
        assertTrue(sender.hasPermission("any.permission"));
        assertEquals("CONSOLE", sender.getName());
    }

    @Test
    void loggerWritesPlainMessages() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        ConsoleLogger logger = new ConsoleLogger(new PrintStream(out), new PrintStream(err), false);

        logger.info("ready");
        logger.error("failed");

        assertEquals("[INFO] ready" + System.lineSeparator(), out.toString());
        assertEquals("[ERROR] failed" + System.lineSeparator(), err.toString());
    }
}
