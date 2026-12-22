package dev.powertodiumx.forms;

import dev.powertodiumx.utilities.Preconditions;

public record TextValue(String value) implements FormValue {
    public TextValue {
        Preconditions.requireNonNull(value, "value");
    }
}
