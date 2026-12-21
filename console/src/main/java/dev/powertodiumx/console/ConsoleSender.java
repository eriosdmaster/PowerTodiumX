package dev.powertodiumx.console;

import dev.powertodiumx.command.CommandSender;
import dev.powertodiumx.utilities.Preconditions;

import java.util.function.Consumer;

public final class ConsoleSender implements CommandSender {
    private final Consumer<String> messageSink;

    public ConsoleSender(Consumer<String> messageSink) {
        this.messageSink = Preconditions.requireNonNull(messageSink, "messageSink");
    }

    @Override
    public String getName() {
        return "CONSOLE";
    }

    @Override
    public boolean hasPermission(String permission) {
        return true;
    }

    @Override
    public void sendMessage(String message) {
        messageSink.accept(Preconditions.requireNonNull(message, "message"));
    }
}
