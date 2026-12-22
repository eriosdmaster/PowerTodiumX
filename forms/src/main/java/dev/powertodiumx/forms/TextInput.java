package dev.powertodiumx.forms;

import dev.powertodiumx.utilities.Preconditions;

public record TextInput(String name, String label, String placeholder, String defaultValue) implements FormElement {
    public TextInput {
        name = Preconditions.requireNotBlank(name, "name");
        label = Preconditions.requireNotBlank(label, "label");
        placeholder = Preconditions.requireNonNull(placeholder, "placeholder");
        defaultValue = Preconditions.requireNonNull(defaultValue, "defaultValue");
    }

    @Override
    public FormValue validate(FormValue value) {
        Preconditions.requireNonNull(value, "value");
        if (!(value instanceof TextValue text)) {
            throw new IllegalArgumentException("Text input " + name + " expects a text value");
        }
        return text;
    }
}
