package dev.powertodiumx.forms;

import dev.powertodiumx.utilities.Preconditions;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public record CustomForm(String title, List<FormElement> elements) implements Form {
    public CustomForm {
        Preconditions.requireNotBlank(title, "title");
        Preconditions.requireNonNull(elements, "elements");
        elements = List.copyOf(elements);
        Set<String> names = new HashSet<>();
        for (FormElement element : elements) {
            Preconditions.requireNonNull(element, "element");
            if (!names.add(element.name())) {
                throw new IllegalArgumentException("Duplicate form element name: " + element.name());
            }
        }
    }

    public CustomFormResponse validate(CustomFormResponse response) {
        Preconditions.requireNonNull(response, "response");
        return respond(response.values());
    }

    public CustomFormResponse respond(List<FormValue> values) {
        Preconditions.requireNonNull(values, "values");
        if (values.size() != elements.size()) {
            throw new IllegalArgumentException("Expected " + elements.size() + " values but received " + values.size());
        }
        List<FormValue> validated = new ArrayList<>();
        for (int index = 0; index < elements.size(); index++) {
            validated.add(elements.get(index).validate(values.get(index)));
        }
        return new CustomFormResponse(List.copyOf(validated));
    }
}
