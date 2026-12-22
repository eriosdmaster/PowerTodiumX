package dev.powertodiumx.command;

import dev.powertodiumx.utilities.Preconditions;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class CommandDispatcher {
    private final Map<String, Command> commands = new ConcurrentHashMap<>();

    public synchronized void register(Command command) {
        Preconditions.requireNonNull(command, "command");
        Set<String> labels = new HashSet<>();
        labels.add(command.getName());
        labels.addAll(command.getAliases());
        for (String label : labels) {
            if (commands.containsKey(label)) {
                throw new IllegalArgumentException("Command label already registered: " + label);
            }
        }
        for (String label : labels) {
            commands.put(label, command);
        }
    }

    public synchronized boolean unregister(String name) {
        Preconditions.requireNotBlank(name, "name");
        Command command = commands.get(name.toLowerCase(Locale.ROOT));
        if (command == null) {
            return false;
        }
        commands.values().removeIf(existing -> existing == command);
        return true;
    }

    public boolean dispatch(CommandSender sender, String input) {
        Preconditions.requireNonNull(sender, "sender");
        Preconditions.requireNonNull(input, "input");
        if (input.isBlank()) {
            return false;
        }
        String trimmed = input.trim();
        int separator = firstWhitespaceIndex(trimmed);
        String label = separator < 0 ? trimmed : trimmed.substring(0, separator);
        String arguments = separator < 0 ? "" : trimmed.substring(separator).trim();
        Command command = commands.get(label.toLowerCase(Locale.ROOT));
        if (command == null) {
            sender.sendMessage("Unknown command: " + label);
            return false;
        }
        try {
            return command.execute(sender, arguments);
        } catch (RuntimeException exception) {
            sender.sendMessage("Command failed: " + exception.getMessage());
            return false;
        }
    }

    public Optional<Command> findCommand(String label) {
        Preconditions.requireNotBlank(label, "label");
        return Optional.ofNullable(commands.get(label.toLowerCase(Locale.ROOT)));
    }

    public Set<String> getCommandNames() {
        return commands.values().stream()
                .map(Command::getName)
                .distinct()
                .sorted()
                .collect(Collectors.toUnmodifiableSet());
    }

    private static int firstWhitespaceIndex(String value) {
        for (int index = 0; index < value.length(); index++) {
            if (Character.isWhitespace(value.charAt(index))) {
                return index;
            }
        }
        return -1;
    }
}
