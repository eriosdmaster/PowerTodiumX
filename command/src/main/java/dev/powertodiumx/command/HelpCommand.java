package dev.powertodiumx.command;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Optional;

public final class HelpCommand extends Command {
    private final CommandDispatcher dispatcher;

    public HelpCommand(CommandDispatcher dispatcher) {
        super("help", Optional.empty(), "?");
        this.dispatcher = Preconditions.requireNonNull(dispatcher, "dispatcher");
    }

    @Override
    protected void executeCommand(CommandSender sender, String arguments) {
        sender.sendMessage("Available commands: " + String.join(", ", dispatcher.getCommandNames()));
    }
}
