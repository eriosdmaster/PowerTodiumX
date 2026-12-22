package dev.powertodiumx.phpruntime;

import com.google.gson.JsonObject;
import dev.powertodiumx.command.Command;
import dev.powertodiumx.command.CommandSender;

import java.util.List;
import java.util.Map;
import java.util.Optional;

final class PhpCommand extends Command {
    private final PhpRuntime runtime;
    private final String callback;

    PhpCommand(String name, List<String> aliases, String permission, PhpRuntime runtime, String callback) {
        super(name, Optional.ofNullable(permission), aliases.toArray(String[]::new));
        this.runtime = runtime;
        this.callback = callback;
    }

    @Override
    protected void executeCommand(CommandSender sender, String arguments) {
        JsonObject result = runtime.request("command.execute", Map.of(
                "callback", callback,
                "sender", sender.getName(),
                "arguments", arguments));
        if (result.has("output") && !result.get("output").isJsonNull()) {
            sender.sendMessage(result.get("output").getAsString());
        }
    }
}
