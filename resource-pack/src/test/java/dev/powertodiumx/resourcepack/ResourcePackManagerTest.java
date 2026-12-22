package dev.powertodiumx.resourcepack;

import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackChunkDataPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackChunkRequestPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackDataInfoPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackStackPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePacksInfoPacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ResourcePackManagerTest {
    @TempDir
    Path temp;

    @Test
    void distributesPacksThroughTheCompleteClientFlow() throws Exception {
        UUID baseId = UUID.randomUUID();
        UUID dependentId = UUID.randomUUID();
        Path root = temp.resolve("packs");
        createPack(root.resolve("base"), baseId, "1.0.0", null);
        createPack(root.resolve("dependent"), dependentId, "1.2.3", baseId);
        ResourcePackManager manager = new ResourcePackManager(root);
        assertEquals(List.of(baseId, dependentId), manager.inspect().stream().map(ResourcePackMetadata::id).toList());

        List<BedrockPacket> sent = new ArrayList<>();
        Map<UUID, ByteArrayOutputStream> chunkBytes = new HashMap<>();
        ResourcePackSender sender = packet -> {
            if (packet instanceof ResourcePackChunkDataPacket chunk) {
                byte[] bytes = new byte[chunk.getData().readableBytes()];
                chunk.getData().getBytes(chunk.getData().readerIndex(), bytes);
                chunkBytes.computeIfAbsent(chunk.getPackId(), ignored -> new ByteArrayOutputStream()).writeBytes(bytes);
            }
            sent.add(packet);
        };
        manager.start("player", sender);
        assertEquals(ResourcePackManager.State.INFO_SENT, manager.getState("player"));
        ResourcePacksInfoPacket info = (ResourcePacksInfoPacket) sent.get(0);
        assertEquals(2, info.getResourcePackInfos().size());
        assertEquals(new UUID(0, 0), info.getWorldTemplateId());
        assertEquals("", info.getWorldTemplateVersion());

        ResourcePackClientResponsePacket send = new ResourcePackClientResponsePacket();
        send.setStatus(ResourcePackClientResponsePacket.Status.SEND_PACKS);
        manager.handleResponse("player", send);
        List<ResourcePackDataInfoPacket> dataInfo = sent.stream()
                .filter(ResourcePackDataInfoPacket.class::isInstance)
                .map(ResourcePackDataInfoPacket.class::cast).toList();
        assertEquals(2, dataInfo.size());

        for (ResourcePackDataInfoPacket infoPacket : dataInfo) {
            for (int chunk = 0; chunk < infoPacket.getChunkCount(); chunk++) {
                ResourcePackChunkRequestPacket request = new ResourcePackChunkRequestPacket();
                request.setPackId(infoPacket.getPackId());
                request.setPackVersion(infoPacket.getPackVersion());
                request.setChunkIndex(chunk);
                manager.handleChunkRequest("player", request);
            }
            assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(chunkBytes.get(infoPacket.getPackId()).toByteArray()),
                    infoPacket.getHash());
        }
        assertEquals(ResourcePackManager.State.CHUNKS_SENT, manager.getState("player"));

        ResourcePackClientResponsePacket haveAll = new ResourcePackClientResponsePacket();
        haveAll.setStatus(ResourcePackClientResponsePacket.Status.HAVE_ALL_PACKS);
        manager.handleResponse("player", haveAll);
        ResourcePackStackPacket stack = (ResourcePackStackPacket) sent.get(sent.size() - 1);
        assertEquals(List.of(baseId.toString(), dependentId.toString()),
                stack.getResourcePacks().stream().map(ResourcePackStackPacket.Entry::getPackId).toList());

        ResourcePackClientResponsePacket completed = new ResourcePackClientResponsePacket();
        completed.setStatus(ResourcePackClientResponsePacket.Status.COMPLETED);
        manager.handleResponse("player", completed);
        assertEquals(ResourcePackManager.State.COMPLETED, manager.getState("player"));
        manager.close("player");
        assertThrows(IllegalArgumentException.class, () -> manager.getState("player"));
    }

    @Test
    void rejectsInvalidManifestsAndDependencyCycles() throws Exception {
        Path invalid = temp.resolve("invalid");
        Files.createDirectories(invalid.resolve("bad"));
        Files.writeString(invalid.resolve("bad/manifest.json"), "{}");
        assertThrows(IOException.class, () -> new ResourcePackManager(invalid));

        Path cycle = temp.resolve("cycle");
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        createPack(cycle.resolve("first"), first, "1.0.0", second);
        createPack(cycle.resolve("second"), second, "1.0.0", first);
        assertThrows(IOException.class, () -> new ResourcePackManager(cycle));
    }

    private void createPack(Path directory, UUID id, String version, UUID dependency) throws IOException {
        Files.createDirectories(directory.resolve("textures"));
        String[] parts = version.split("\\.");
        String dependencies = dependency == null ? "[]" : "[{\"uuid\":\"" + dependency + "\",\"version\":[1,0,0]}]";
        Files.writeString(directory.resolve("manifest.json"), """
                {
                  "header": {"uuid": "%s", "version": [%s, %s, %s]},
                  "modules": [{"type": "resources", "uuid": "%s-module", "version": [1, 0, 0]}],
                  "dependencies": %s
                }
                """.formatted(id, parts[0], parts[1], parts[2], id, dependencies));
        Files.writeString(directory.resolve("textures/texture.png"), "png-" + id);
    }
}
