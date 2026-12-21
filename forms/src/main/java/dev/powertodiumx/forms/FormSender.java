package dev.powertodiumx.forms;

public interface FormSender {
    String getName();

    void sendForm(String formId, Form form);
}
