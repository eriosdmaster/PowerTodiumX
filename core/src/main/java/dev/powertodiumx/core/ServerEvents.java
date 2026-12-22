package dev.powertodiumx.core;

import dev.powertodiumx.events.Event;
import dev.powertodiumx.forms.Form;
import dev.powertodiumx.forms.FormResponse;

public final class ServerEvents {
    private ServerEvents() {
    }

    public record FormSubmitted(PowerTodiumServer server, String player, Form form, FormResponse response) implements Event {
    }

    public record Starting(PowerTodiumServer server) implements Event {
    }

    public record Started(PowerTodiumServer server) implements Event {
    }

    public record Stopping(PowerTodiumServer server) implements Event {
    }

    public record Stopped(PowerTodiumServer server) implements Event {
    }
}
