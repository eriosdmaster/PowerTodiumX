package dev.powertodiumx.network.session;

import dev.powertodiumx.forms.Form;
import dev.powertodiumx.forms.FormJson;
import dev.powertodiumx.forms.FormManager;
import dev.powertodiumx.forms.FormResponse;
import dev.powertodiumx.forms.FormSender;
import dev.powertodiumx.network.Session;
import dev.powertodiumx.utilities.Preconditions;

import java.util.UUID;

public final class NetworkFormBridge {
    private final ClientSessionManager sessions;
    private final FormManager forms;

    public NetworkFormBridge(ClientSessionManager sessions, FormManager forms) {
        this.sessions = Preconditions.requireNonNull(sessions, "sessions");
        this.forms = Preconditions.requireNonNull(forms, "forms");
    }

    public FormSender sender(UUID playerId) {
        Preconditions.requireNonNull(playerId, "playerId");
        ClientSessionManager.ClientSession client = sessions.findClientSession(playerId)
                .orElseThrow(() -> new IllegalArgumentException("No client session for player " + playerId));
        String name = client.identity() == null ? playerId.toString() : client.identity().name();
        return new NetworkFormSender(sessions, client.session(), name);
    }

    public void handle(Session session, int formId, String data) {
        Preconditions.requireNonNull(session, "session");
        String id = Integer.toString(formId);
        Form form = forms.getForm(id).orElse(null);
        if (form == null) {
            return;
        }
        FormResponse response = FormJson.responseFromJson(form, data);
        forms.submit(id, response);
    }
}
