package dev.powertodiumx.forms;

import dev.powertodiumx.utilities.Preconditions;

import java.util.List;

public record Dropdown(String name, String label, List<String> options, int defaultIndex) implements FormElement {
    public Dropdown {
        name = Preconditions.requireNotBlank(name, "name");
        label = Preconditions.requireNotBlank(label, "label");
        Preconditions.requireNonNull(options, "options");
        options = List.copyOf(options);
        if (options.isEmpty()) {
            throw new IllegalArgumentException("options must not be empty");
        }
        options.forEach(option -> Preconditions.requireNotBlank(option, "option"));
        if (defaultIndex < 0 || defaultIndex >= options.size()) {
            throw new IllegalArgumentException("defaultIndex out of range: " + defaultIndex);
        }
    }

    @Override
    public FormValue validate(FormValue value) {
        Preconditions.requireNonNull(value, "value");
        if (!(value instanceof DropdownValue dropdown)) {
            throw new IllegalArgumentException("Dropdown " + name + " expects a dropdown value");
        }
        if (dropdown.index() < 0 || dropdown.index() >= options.size()) {
            throw new IllegalArgumentException("Dropdown index out of range: " + dropdown.index());
        }
        return dropdown;
    }
}
