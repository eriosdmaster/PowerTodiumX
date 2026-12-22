package dev.powertodiumx.forms;

@FunctionalInterface
public interface FormSenderProvider {
    FormSender sender(String playerId, String playerName);
}
