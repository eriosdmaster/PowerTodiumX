package dev.powertodiumx.command;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandDispatcherTest {
    @Test
    void dispatchesAliasWithArguments() {
        CommandDispatcher dispatcher = new CommandDispatcher();
        RecordingCommand command = new RecordingCommand();
        dispatcher.register(command);
        TestSender sender = new TestSender(Set.of("test.ping"));

        assertTrue(dispatcher.dispatch(sender, "p hello world"));
        assertEquals(List.of("hello world"), command.arguments);
    }

    @Test
    void deniesMissingPermission() {
        CommandDispatcher dispatcher = new CommandDispatcher();
        RecordingCommand command = new RecordingCommand();
        dispatcher.register(command);
        TestSender sender = new TestSender(Set.of());

        assertFalse(dispatcher.dispatch(sender, "ping"));
        assertEquals(List.of(), command.arguments);
        assertEquals(1, sender.messages.size());
    }

    @Test
    void reportsUnknownCommand() {
        CommandDispatcher dispatcher = new CommandDispatcher();
        TestSender sender = new TestSender(Set.of());

        assertFalse(dispatcher.dispatch(sender, "missing"));
        assertEquals(List.of("Unknown command: missing"), sender.messages);
    }

    @Test
    void rejectsDuplicateLabels() {
        CommandDispatcher dispatcher = new CommandDispatcher();
        dispatcher.register(new RecordingCommand());

        assertThrows(IllegalArgumentException.class, () -> dispatcher.register(new RecordingCommand()));
    }

    private static final class RecordingCommand extends Command {
        private final List<String> arguments = new ArrayList<>();

        private RecordingCommand() {
            super("ping", Optional.of("test.ping"), "p");
        }

        @Override
        protected void executeCommand(CommandSender sender, String arguments) {
            this.arguments.add(arguments);
        }
    }

    private static final class TestSender implements CommandSender {
        private final Set<String> permissions;
        private final List<String> messages = new ArrayList<>();

        private TestSender(Set<String> permissions) {
            this.permissions = permissions;
        }

        @Override
        public String getName() {
            return "test";
        }

        @Override
        public boolean hasPermission(String permission) {
            return permissions.contains(permission);
        }

        @Override
        public void sendMessage(String message) {
            messages.add(message);
        }
    }
}
