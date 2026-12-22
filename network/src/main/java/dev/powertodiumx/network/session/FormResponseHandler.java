package dev.powertodiumx.network.session;

import dev.powertodiumx.network.Session;

@FunctionalInterface
public interface FormResponseHandler {
    void handle(Session session, int formId, String data);
}
