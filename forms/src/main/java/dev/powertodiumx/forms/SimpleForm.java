package dev.powertodiumx.forms;

import dev.powertodiumx.utilities.Preconditions;

import java.util.List;
import java.util.OptionalInt;

public record SimpleForm(String title, String content, List<String> buttons) implements Form {
    public SimpleForm {
        Preconditions.requireNotBlank(title, "title");
        Preconditions.requireNonNull(content, "content");
        Preconditions.requireNonNull(buttons, "buttons");
        buttons = List.copyOf(buttons);
        if (buttons.isEmpty()) {
            throw new IllegalArgumentException("buttons must not be empty");
        }
        buttons.forEach(button -> Preconditions.requireNotBlank(button, "button"));
    }

    public SimpleFormResponse respond(int buttonIndex) {
        return validate(new SimpleFormResponse(OptionalInt.of(buttonIndex)));
    }

    public SimpleFormResponse validate(SimpleFormResponse response) {
        Preconditions.requireNonNull(response, "response");
        if (response.selectedButton().isPresent()) {
            int buttonIndex = response.selectedButton().orElseThrow();
            if (buttonIndex < 0 || buttonIndex >= buttons.size()) {
                throw new IllegalArgumentException("Button index out of range: " + buttonIndex);
            }
        }
        return response;
    }

    public SimpleFormResponse close() {
        return new SimpleFormResponse(OptionalInt.empty());
    }
}
