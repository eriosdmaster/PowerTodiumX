package org.powertodium.server.resourcepack;

import io.netty.buffer.ByteBuf;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackChunkRequestPacket;
import org.cloudburstmc.protocol.bedrock.data.PackType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ResourcePackManagerTest {
    @TempDir Path temporary;

    @Test void loadsResourceAndBehaviorPacksAndServesBoundedChunks() throws Exception {
        Path resources=Files.createDirectories(temporary.resolve("resource_packs"));
        Path behaviors=Files.createDirectories(temporary.resolve("behavior_packs"));
        UUID resourceId=UUID.fromString("12345678-1234-1234-1234-123456789abc");
        UUID behaviorId=UUID.fromString("87654321-4321-4321-4321-cba987654321");
        Files.write(resources.resolve("ui.mcpack"), packZip(resourceId,"UI Pack","resources"));
        Path behavior=Files.createDirectories(behaviors.resolve("behavior-demo"));
        Files.write(behavior.resolve("manifest.json"), manifest(behaviorId,"Behavior Demo","data"));

        Files.writeString(resources.resolve("resource_packs.yml"), """
                force_resources: true
                resource_stack:
                  - ui.mcpack
                behavior_stack:
                  - behavior-demo
                subpacks:
                  ui.mcpack: hd
                cdn_url: "https://cdn.example.test"
                cdn_bind: "127.0.0.1"
                cdn_port: 0
                """);
        ResourcePackManager manager=new ResourcePackManager(resources,behaviors,1024,false);

        assertTrue(Files.exists(resources.resolve("resource_packs.yml")));
        assertTrue(manager.required());
        assertEquals(1,manager.resourcePacks().size());
        assertEquals("hd",manager.get(resourceId).subPackName());
        assertEquals("https://cdn.example.test/packs/"+resourceId+"/1.0.0",manager.get(resourceId).cdnUrl());
        assertEquals(1,manager.behaviorPacks().size());
        assertEquals(PackType.RESOURCES,manager.get(resourceId).type());
        assertEquals(PackType.BEHAVIOR,manager.get(behaviorId).type());
        assertFalse(manager.required());

        ResourcePackChunkRequestPacket request=new ResourcePackChunkRequestPacket();
        request.setPackId(resourceId);
        request.setPackVersion("1.0.0");
        request.setChunk(0);
        var chunk=manager.createChunk(request);
        try {
            ByteBuf bytes=chunk.getChunkData();
            assertTrue(bytes.readableBytes()>0);
            assertEquals(0,chunk.getChunkID());
            assertEquals(0L,chunk.getByteOffset());
        } finally { chunk.release(); }

        assertNotNull(manager.packFromClientId(resourceId+"_1.0.0"));
        Files.write(resources.resolve("second.mcpack"),packZip(UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"),"Second","resources"));
        assertEquals(3,manager.reload());
        assertEquals(2,manager.resourcePacks().size());
        assertThrows(IllegalArgumentException.class,()->{
            request.setChunk(999);
            manager.createChunk(request);
        });
    }

    private static byte[] manifest(UUID id,String name,String moduleType) {
        return ("{\"format_version\":2,\"header\":{\"name\":\""+name+"\",\"uuid\":\""+id+"\",\"version\":[1,0,0]},"
                +"\"modules\":[{\"type\":\""+moduleType+"\",\"uuid\":\""+UUID.randomUUID()+"\",\"version\":[1,0,0]}]}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static byte[] packZip(UUID id,String name,String moduleType) throws Exception {
        ByteArrayOutputStream output=new ByteArrayOutputStream();
        try(ZipOutputStream zip=new ZipOutputStream(output)){
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(manifest(id,name,moduleType));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("textures/README.txt"));
            zip.write("pack payload".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return output.toByteArray();
    }
}
