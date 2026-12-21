package dev.powertodiumx.server;

import dev.powertodiumx.command.Command;
import dev.powertodiumx.command.CommandSender;
import dev.powertodiumx.core.PowerTodiumServer;
import dev.powertodiumx.utilities.Preconditions;

import java.util.Optional;

final class StopCommand extends Command {
    private final PowerTodiumServer server;

    StopCommand(PowerTodiumServer server) {
        super("stop", Optional.of("server.stop"), "end");
        this.server = Preconditions.requireNonNull(server, "server");
    }

    @Override
    protected void executeCommand(CommandSender sender, String arguments) {
        sender.sendMessage("Stopping server.");
        server.stop();
    }
}
