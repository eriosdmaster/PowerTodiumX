package dev.powertodiumx.command;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public abstract class Command {
    private final String name;
    private final Set<String> aliases;
    private final Optional<String> permission;

    protected Command(String name, Optional<String> permission, String... aliases) {
        this.name = Preconditions.requireNotBlank(name, "name").toLowerCase(Locale.ROOT);
        this.permission = Preconditions.requireNonNull(permission, "permission");
        Preconditions.requireNonNull(aliases, "aliases");
        this.aliases = Arrays.stream(aliases)
                .map(alias -> Preconditions.requireNotBlank(alias, "alias").toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    public final boolean execute(CommandSender sender, String arguments) {
        Preconditions.requireNonNull(sender, "sender");
        Preconditions.requireNonNull(arguments, "arguments");
        if (permission.isPresent() && !sender.hasPermission(permission.get())) {
            sender.sendMessage("You don't have permission to use this command.");
            return false;
        }
        executeCommand(sender, arguments);
        return true;
    }

    protected abstract void executeCommand(CommandSender sender, String arguments);

    public final boolean matches(String label) {
        Preconditions.requireNotBlank(label, "label");
        String normalized = label.toLowerCase(Locale.ROOT);
        return name.equals(normalized) || aliases.contains(normalized);
    }

    public final String getName() {
        return name;
    }

    public final Set<String> getAliases() {
        return aliases;
    }

    public final Optional<String> getPermission() {
        return permission;
    }
}
