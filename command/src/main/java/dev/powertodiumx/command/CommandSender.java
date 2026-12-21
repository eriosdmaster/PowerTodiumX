package dev.powertodiumx.command;

import dev.powertodiumx.permission.PermissionSubject;

public interface CommandSender extends PermissionSubject {
    String getName();

    void sendMessage(String message);
}
