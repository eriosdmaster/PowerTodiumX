package dev.powertodiumx.core;

import dev.powertodiumx.events.Event;

public final class ServerEvents {
    private ServerEvents() {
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
