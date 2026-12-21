package dev.powertodiumx.forms;

@FunctionalInterface
public interface FormCallback {
    void onResponse(FormSender sender, Form form, FormResponse response);
}
