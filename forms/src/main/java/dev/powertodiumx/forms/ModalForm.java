package dev.powertodiumx.forms;

import dev.powertodiumx.utilities.Preconditions;

public record ModalForm(String title, String content, String yesText, String noText) implements Form {
    public ModalForm {
        Preconditions.requireNotBlank(title, "title");
        Preconditions.requireNonNull(content, "content");
        Preconditions.requireNotBlank(yesText, "yesText");
        Preconditions.requireNotBlank(noText, "noText");
    }

    public ModalFormResponse validate(ModalFormResponse response) {
        return Preconditions.requireNonNull(response, "response");
    }

    public ModalFormResponse confirm() {
        return new ModalFormResponse(ModalFormResponse.Decision.CONFIRMED);
    }

    public ModalFormResponse deny() {
        return new ModalFormResponse(ModalFormResponse.Decision.DENIED);
    }

    public ModalFormResponse close() {
        return new ModalFormResponse(ModalFormResponse.Decision.CLOSED);
    }
}
