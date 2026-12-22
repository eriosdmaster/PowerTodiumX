package dev.powertodiumx.network.session;

import dev.powertodiumx.forms.Form;
import dev.powertodiumx.forms.FormJson;
import dev.powertodiumx.forms.FormSender;
import dev.powertodiumx.network.Session;
import dev.powertodiumx.utilities.Preconditions;
import org.cloudburstmc.protocol.bedrock.packet.ModalFormRequestPacket;

public final class NetworkFormSender implements FormSender {
    private final ClientSessionManager sessions;
    private final Session session;
    private final String name;

    public NetworkFormSender(ClientSessionManager sessions, Session session, String name) {
        this.sessions = Preconditions.requireNonNull(sessions, "sessions");
        this.session = Preconditions.requireNonNull(session, "session");
        this.name = Preconditions.requireNonNull(name, "name");
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public void sendForm(String formId, Form form) {
        Preconditions.requireNotBlank(formId, "formId");
        Preconditions.requireNonNull(form, "form");
        ModalFormRequestPacket packet = new ModalFormRequestPacket();
        packet.setFormId(parseFormId(formId));
        packet.setFormData(FormJson.toJson(form));
        if (!sessions.send(session, packet)) {
            throw new IllegalArgumentException("No client session for " + session.getId());
        }
    }

    static int parseFormId(String formId) {
        try {
            return Integer.parseInt(formId);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Form id must be numeric for the Bedrock protocol: " + formId, exception);
        }
    }
}
