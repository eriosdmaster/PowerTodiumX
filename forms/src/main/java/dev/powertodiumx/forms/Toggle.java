package dev.powertodiumx.forms;

import dev.powertodiumx.utilities.Preconditions;

public record Toggle(String name, String label, boolean defaultValue) implements FormElement {
    public Toggle {
        name = Preconditions.requireNotBlank(name, "name");
        label = Preconditions.requireNotBlank(label, "label");
    }

    @Override
    public FormValue validate(FormValue value) {
        Preconditions.requireNonNull(value, "value");
        if (!(value instanceof ToggleValue toggle)) {
            throw new IllegalArgumentException("Toggle " + name + " expects a boolean value");
        }
        return toggle;
    }
}
