package org.powertodium.server.resourcepack;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small read-only HTTP endpoint for immutable Bedrock resource-pack archive URLs. */
public final class ResourcePackCdnServer implements AutoCloseable {
    private final HttpServer server;
    private final ExecutorService executor;

    public ResourcePackCdnServer(ResourcePackManager packs, String bind, int port) throws IOException {
        if (packs == null || port < 1 || port > 65535) throw new IllegalArgumentException("Invalid resource pack CDN configuration");
        this.server = HttpServer.create(new InetSocketAddress(bind, port), 64);
        this.executor = Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "PowerTodiumX-Pack-CDN");
            thread.setDaemon(true);
            return thread;
        });
        server.setExecutor(executor);
        server.createContext("/packs/", exchange -> serve(packs, exchange));
        server.start();
    }

    private static void serve(ResourcePackManager packs, HttpExchange exchange) throws IOException {
        try {
            String method = exchange.getRequestMethod();
            if (!method.equals("GET") && !method.equals("HEAD")) {
                exchange.getResponseHeaders().set("Allow", "GET, HEAD");
                respond(exchange, 405, "Method Not Allowed");
                return;
            }
            String path = exchange.getRequestURI().getPath();
            String[] parts = path.substring("/packs/".length()).split("/", -1);
            if (parts.length != 2) {
                respond(exchange, 404, "Not Found");
                return;
            }
            java.util.UUID id;
            try { id = java.util.UUID.fromString(parts[0]); }
            catch (IllegalArgumentException e) { respond(exchange, 404, "Not Found"); return; }
            ResourcePackManager.Pack pack = packs.get(id);
            if (pack == null || !pack.version().equals(parts[1])) {
                respond(exchange, 404, "Not Found");
                return;
            }
            byte[] content = pack.content();
            String etag = "\"" + java.util.HexFormat.of().formatHex(pack.sha256()) + "\"";
            exchange.getResponseHeaders().set("Content-Type", "application/zip");
            exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + id + ".mcpack\"");
            exchange.getResponseHeaders().set("Cache-Control", "public, max-age=31536000, immutable");
            exchange.getResponseHeaders().set("ETag", etag);
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            if (etag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) {
                exchange.sendResponseHeaders(304, -1);
                return;
            }
            exchange.sendResponseHeaders(200, method.equals("HEAD") ? -1 : content.length);
            if (method.equals("GET")) exchange.getResponseBody().write(content);
        } finally {
            exchange.close();
        }
    }

    private static void respond(HttpExchange exchange, int status, String message) throws IOException {
        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    @Override public void close() {
        server.stop(1);
        executor.shutdownNow();
    }
}
