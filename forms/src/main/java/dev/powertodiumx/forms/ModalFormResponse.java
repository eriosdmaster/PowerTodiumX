package dev.powertodiumx.forms;

import dev.powertodiumx.utilities.Preconditions;

public record ModalFormResponse(Decision decision) implements FormResponse {
    public ModalFormResponse {
        Preconditions.requireNonNull(decision, "decision");
    }

    public enum Decision {
        CONFIRMED,
        DENIED,
        CLOSED
    }
}
