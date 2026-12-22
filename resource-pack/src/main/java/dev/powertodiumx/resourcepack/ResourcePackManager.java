package dev.powertodiumx.resourcepack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.powertodiumx.utilities.Preconditions;
import io.netty.buffer.Unpooled;
import io.netty.util.ReferenceCounted;
import org.cloudburstmc.protocol.bedrock.data.ResourcePackType;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackChunkDataPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackChunkRequestPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackDataInfoPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackStackPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePacksInfoPacket;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class ResourcePackManager {
    public static final int MAX_CHUNK_SIZE = 1024 * 1024;
    public static final int MAX_PACK_SIZE = 50 * 1024 * 1024;

    private final List<ResourcePack> packs;
    private final Map<UUID, ResourcePack> byId = new HashMap<>();
    private final Map<String, Session> sessions = new HashMap<>();
    private final Map<ResourcePack, ResourcePackMetadata> metadataCache = new HashMap<>();

    public ResourcePackManager(Path root) throws IOException {
        this.packs = order(ResourcePack.discover(root));
        for (ResourcePack pack : packs) {
            byId.put(metadata(pack).id(), pack);
        }
    }

    public synchronized List<ResourcePackMetadata> inspect() throws IOException {
        List<ResourcePackMetadata> result = new ArrayList<>();
        for (ResourcePack pack : packs) {
            result.add(metadata(pack));
        }
        return List.copyOf(result);
    }

    public synchronized void start(String playerId, ResourcePackSender sender) throws IOException {
        Preconditions.requireNotBlank(playerId, "playerId");
        Preconditions.requireNonNull(sender, "sender");
        if (sessions.containsKey(playerId)) {
            throw new IllegalStateException("Resource pack session already started: " + playerId);
        }
        ResourcePacksInfoPacket packet = new ResourcePacksInfoPacket();
        packet.setForcedToAccept(false);
        packet.setHasAddonPacks(!packs.isEmpty());
        packet.setScriptingEnabled(false);
        packet.setWorldTemplateId(new UUID(0, 0));
        packet.setWorldTemplateVersion("");
        for (ResourcePack pack : packs) {
            ResourcePackMetadata metadata = metadata(pack);
            packet.getResourcePackInfos().add(new ResourcePacksInfoPacket.Entry(
                    metadata.id(), metadata.version(), metadata.size(), "", "", "", false, false, true, ""));
        }
        sender.send(packet);
        sessions.put(playerId, new Session(State.INFO_SENT, sender));
    }

    public synchronized void handleResponse(String playerId, ResourcePackClientResponsePacket response) throws IOException {
        Preconditions.requireNonNull(response, "response");
        Session session = session(playerId);
        if (response.getStatus() == null) {
            throw new IllegalArgumentException("Resource pack response status is required");
        }
        switch (response.getStatus()) {
            case REFUSED -> session.state = State.REFUSED;
            case SEND_PACKS -> {
                requireState(session, State.INFO_SENT);
                Set<UUID> requested = response.getPackIds().stream().map(UUID::fromString).collect(java.util.stream.Collectors.toSet());
                if (!requested.isEmpty() && !byId.keySet().containsAll(requested)) {
                    throw new IllegalArgumentException("Response requested an unknown resource pack");
                }
                for (ResourcePack pack : packs) {
                    UUID id = metadata(pack).id();
                    if (requested.isEmpty() || requested.contains(id)) {
                        if (!byId.containsKey(id)) throw new IllegalArgumentException("Unknown resource pack: " + id);
                        sendDataInfo(session, pack, sender(session));
                    }
                }
                session.state = State.DATA_INFO_SENT;
            }
            case HAVE_ALL_PACKS -> {
                requireState(session, State.DATA_INFO_SENT, State.CHUNKS_SENT);
                sendStack(session);
            }
            case COMPLETED -> {
                requireState(session, State.STACK_SENT);
                session.state = State.COMPLETED;
            }
            case NONE -> throw new IllegalArgumentException("Resource pack response has no status");
        }
    }

    public synchronized void handleChunkRequest(String playerId, ResourcePackChunkRequestPacket request) throws IOException {
        Preconditions.requireNonNull(request, "request");
        Session session = session(playerId);
        requireState(session, State.DATA_INFO_SENT, State.CHUNKS_SENT);
        ResourcePack pack = byId.get(request.getPackId());
        if (pack == null || !metadata(pack).version().equals(request.getPackVersion())) {
            throw new IllegalArgumentException("Chunk requested for an unknown pack or version");
        }
        PackData data = session.data.computeIfAbsent(pack, this::archive);
        if (request.getChunkIndex() < 0 || request.getChunkIndex() >= data.chunkCount()) {
            throw new IllegalArgumentException("Chunk index out of range: " + request.getChunkIndex());
        }
        int offset = request.getChunkIndex() * MAX_CHUNK_SIZE;
        int length = Math.min(MAX_CHUNK_SIZE, data.bytes().length - offset);
        ResourcePackChunkDataPacket packet = new ResourcePackChunkDataPacket();
        packet.setPackId(request.getPackId());
        packet.setPackVersion(request.getPackVersion());
        packet.setChunkIndex(request.getChunkIndex());
        packet.setProgress(offset);
        packet.setData(Unpooled.wrappedBuffer(data.bytes(), offset, length));
        try {
            sender(session).send(packet);
        } finally {
            if (packet.refCnt() > 0) packet.release();
        }
        session.chunks.add(request.getChunkIndex());
        if (session.chunks.size() == data.chunkCount()) {
            session.state = State.CHUNKS_SENT;
        }
    }

    public synchronized State getState(String playerId) {
        return session(playerId).state;
    }

    public synchronized void close(String playerId) {
        if (playerId != null) {
            sessions.remove(playerId);
        }
    }

    private ResourcePackSender sender(Session session) {
        if (session.sender == null) throw new IllegalStateException("No resource pack sender for session");
        return session.sender;
    }

    private Session session(String playerId) {
        Preconditions.requireNotBlank(playerId, "playerId");
        Session session = sessions.get(playerId);
        if (session == null) throw new IllegalArgumentException("Unknown resource pack session: " + playerId);
        return session;
    }

    private void requireState(Session session, State... states) {
        for (State state : states) if (session.state == state) return;
        throw new IllegalStateException("Invalid resource pack state: " + session.state);
    }

    private void sendDataInfo(Session session, ResourcePack pack, ResourcePackSender sender) throws IOException {
        ResourcePackMetadata metadata = metadata(pack);
        PackData data = session.data.computeIfAbsent(pack, this::archive);
        ResourcePackDataInfoPacket packet = new ResourcePackDataInfoPacket();
        packet.setPackId(metadata.id());
        packet.setPackVersion(metadata.version());
        packet.setMaxChunkSize(MAX_CHUNK_SIZE);
        packet.setChunkCount(data.chunkCount());
        packet.setCompressedPackSize(data.bytes().length);
        packet.setHash(data.hash());
        packet.setPremium(false);
        packet.setType(ResourcePackType.RESOURCES);
        sender.send(packet);
    }

    private void sendStack(Session session) {
        ResourcePackStackPacket packet = new ResourcePackStackPacket();
        packet.setForcedToAccept(false);
        packet.setGameVersion("1.26.70");
        for (ResourcePack pack : packs) {
            ResourcePackMetadata metadata;
            try {
                metadata = metadata(pack);
            } catch (IOException exception) {
                throw new IllegalStateException(exception);
            }
            packet.getResourcePacks().add(new ResourcePackStackPacket.Entry(
                    metadata.id().toString(), metadata.version(), ""));
        }
        sender(session).send(packet);
        session.state = State.STACK_SENT;
    }

    private PackData archive(ResourcePack pack) {
        try {
            byte[] bytes = createArchive(pack);
            return new PackData(bytes, sha256(bytes), (bytes.length + MAX_CHUNK_SIZE - 1) / MAX_CHUNK_SIZE);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not archive resource pack " + pack.path(), exception);
        }
    }

    private static byte[] createArchive(ResourcePack pack) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            try (var paths = Files.walk(pack.path())) {
                for (Path file : paths.filter(Files::isRegularFile).sorted().toList()) {
                    String name = pack.path().relativize(file).toString().replace('\\', '/');
                    ZipEntry entry = new ZipEntry(name);
                    entry.setTime(0);
                    zip.putNextEntry(entry);
                    Files.copy(file, zip);
                    zip.closeEntry();
                }
            }
        }
        if (output.size() > MAX_PACK_SIZE) throw new IOException("Resource pack exceeds size limit");
        return output.toByteArray();
    }

    private static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private ResourcePackMetadata metadata(ResourcePack pack) throws IOException {
        ResourcePackMetadata cached = metadataCache.get(pack);
        if (cached != null) {
            return cached;
        }
        ResourcePackMetadata created = readMetadata(pack);
        metadataCache.put(pack, created);
        return created;
    }

    private static ResourcePackMetadata readMetadata(ResourcePack pack) throws IOException {
        JsonObject manifest = JsonParser.parseString(pack.manifestJson()).getAsJsonObject();
        JsonObject header = manifest.getAsJsonObject("header");
        if (header == null || !header.has("uuid") || !header.has("version")) {
            throw new IOException("Resource pack manifest requires header.uuid and header.version");
        }
        UUID id;
        try {
            id = UUID.fromString(header.get("uuid").getAsString());
        } catch (IllegalArgumentException exception) {
            throw new IOException("Invalid resource pack UUID", exception);
        }
        JsonArray version = header.getAsJsonArray("version");
        if (version.size() != 3) throw new IOException("Resource pack version must contain three integers");
        List<Integer> parts = new ArrayList<>();
        for (var element : version) parts.add(element.getAsInt());
        String versionText = parts.get(0) + "." + parts.get(1) + "." + parts.get(2);
        boolean resources = false;
        if (manifest.has("modules")) {
            for (var element : manifest.getAsJsonArray("modules")) {
                JsonObject module = element.getAsJsonObject();
                if (module.has("type") && "resources".equals(module.get("type").getAsString())) resources = true;
            }
        }
        if (!resources) throw new IOException("Resource pack manifest requires a resources module");
        long size = createArchive(pack).length;
        return new ResourcePackMetadata(id, versionText, size, dependencies(manifest));
    }

    private static List<String> dependencies(JsonObject manifest) {
        List<String> result = new ArrayList<>();
        if (manifest.has("dependencies")) {
            for (var element : manifest.getAsJsonArray("dependencies")) {
                JsonObject dependency = element.getAsJsonObject();
                if (dependency.has("uuid")) result.add(dependency.get("uuid").getAsString());
            }
        }
        return List.copyOf(result);
    }

    private List<ResourcePack> order(List<ResourcePack> packs) throws IOException {
        Map<UUID, ResourcePack> byId = new HashMap<>();
        for (ResourcePack pack : packs) byId.put(metadata(pack).id(), pack);
        List<ResourcePack> result = new ArrayList<>();
        Set<UUID> visiting = new HashSet<>();
        Set<UUID> visited = new HashSet<>();
        for (ResourcePack pack : packs) visit(pack, byId, visiting, visited, result);
        return result;
    }

    private void visit(ResourcePack pack, Map<UUID, ResourcePack> byId,
                              Set<UUID> visiting, Set<UUID> visited, List<ResourcePack> result) throws IOException {
        UUID id = metadata(pack).id();
        if (visited.contains(id)) return;
        if (!visiting.add(id)) throw new IOException("Resource pack dependency cycle at: " + id);
        for (String dependency : metadata(pack).dependencies()) {
            try {
                ResourcePack required = byId.get(UUID.fromString(dependency));
                if (required != null) visit(required, byId, visiting, visited, result);
            } catch (IllegalArgumentException exception) {
                throw new IOException("Invalid resource pack dependency UUID: " + dependency, exception);
            }
        }
        visiting.remove(id);
        visited.add(id);
        result.add(pack);
    }

    public enum State { INFO_SENT, DATA_INFO_SENT, CHUNKS_SENT, STACK_SENT, COMPLETED, REFUSED }

    private static final class Session {
        private State state;
        private ResourcePackSender sender;
        private final Map<ResourcePack, PackData> data = new HashMap<>();
        private final Set<Integer> chunks = new HashSet<>();

        private Session(State state, ResourcePackSender sender) {
            this.state = state;
            this.sender = sender;
        }
    }

    private record PackData(byte[] bytes, byte[] hash, int chunkCount) {
    }
}
