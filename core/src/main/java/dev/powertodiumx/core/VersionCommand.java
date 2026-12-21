package dev.powertodiumx.core;

import dev.powertodiumx.command.Command;
import dev.powertodiumx.command.CommandSender;

import java.util.Optional;

final class VersionCommand extends Command {
    VersionCommand() {
        super("version", Optional.empty(), "ver");
    }

    @Override
    protected void executeCommand(CommandSender sender, String arguments) {
        sender.sendMessage(PowerTodiumServer.NAME + " " + PowerTodiumServer.VERSION);
    }
}
