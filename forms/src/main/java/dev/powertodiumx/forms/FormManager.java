package dev.powertodiumx.forms;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public final class FormManager {
    private final Map<String, PendingForm> pendingForms = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private volatile FormCallback callback;

    public FormManager(FormCallback callback) {
        this.callback = Preconditions.requireNonNull(callback, "callback");
    }

    public void setCallback(FormCallback callback) {
        this.callback = Preconditions.requireNonNull(callback, "callback");
    }

    public String send(FormSender sender, Form form) {
        Preconditions.requireNonNull(sender, "sender");
        Preconditions.requireNonNull(form, "form");
        String formId = Long.toString(ids.incrementAndGet());
        PendingForm pending = new PendingForm(sender, form);
        pendingForms.put(formId, pending);
        try {
            sender.sendForm(formId, form);
        } catch (RuntimeException exception) {
            pendingForms.remove(formId, pending);
            throw exception;
        }
        return formId;
    }

    public void submit(String formId, FormResponse response) {
        Preconditions.requireNotBlank(formId, "formId");
        Preconditions.requireNonNull(response, "response");
        PendingForm pending = pendingForms.get(formId);
        if (pending == null) {
            throw new IllegalArgumentException("Unknown or expired form: " + formId);
        }
        FormResponse validated = validateResponse(pending.form(), response);
        if (!pendingForms.remove(formId, pending)) {
            throw new IllegalArgumentException("Form already submitted: " + formId);
        }
        callback.onResponse(pending.sender(), pending.form(), validated);
    }

    public int pendingCount() {
        return pendingForms.size();
    }

    public Optional<Form> getForm(String formId) {
        Preconditions.requireNotBlank(formId, "formId");
        PendingForm pending = pendingForms.get(formId);
        return pending == null ? Optional.empty() : Optional.of(pending.form());
    }

    private static FormResponse validateResponse(Form form, FormResponse response) {
        if (form instanceof SimpleForm simpleForm && response instanceof SimpleFormResponse simpleResponse) {
            return simpleForm.validate(simpleResponse);
        }
        if (form instanceof ModalForm modalForm && response instanceof ModalFormResponse modalResponse) {
            return modalForm.validate(modalResponse);
        }
        if (form instanceof CustomForm customForm && response instanceof CustomFormResponse customResponse) {
            return customForm.validate(customResponse);
        }
        throw new IllegalArgumentException("Response type does not match form");
    }

    private record PendingForm(FormSender sender, Form form) {
    }
}
