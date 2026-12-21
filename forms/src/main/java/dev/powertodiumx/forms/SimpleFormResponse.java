package dev.powertodiumx.forms;

import dev.powertodiumx.utilities.Preconditions;

import java.util.OptionalInt;

public record SimpleFormResponse(OptionalInt selectedButton) implements FormResponse {
    public SimpleFormResponse {
        Preconditions.requireNonNull(selectedButton, "selectedButton");
    }

    public boolean isClosed() {
        return selectedButton.isEmpty();
    }
}
