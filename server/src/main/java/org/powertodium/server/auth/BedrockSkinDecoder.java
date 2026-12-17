package org.powertodium.server.auth;

import com.fasterxml.jackson.databind.JsonNode;
import org.cloudburstmc.protocol.bedrock.data.payload.skin.ArmSizeType;
import org.cloudburstmc.protocol.bedrock.data.payload.skin.SkinImage;
import org.cloudburstmc.protocol.bedrock.data.payload.skin.SerializedSkin;
import org.cloudburstmc.protocol.bedrock.data.payload.skin.TrustedSkinFlag;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Converts verified Bedrock client-data JWT skin claims into the v2259 protocol skin payload. */
final class BedrockSkinDecoder {
    private static final int MAX_IMAGE_BYTES=8*1024*1024;
    private BedrockSkinDecoder(){}

    static SerializedSkin decode(JsonNode claims){
        SerializedSkin skin=new SerializedSkin();
        skin.setID(text(claims,"SkinId","Standard_Custom"));
        skin.setPlayFabID(text(claims,"PlayFabId",""));
        skin.setResourcePatch(decodedText(claims,"SkinResourcePatch",""));
        skin.setImageData(image(claims,"SkinData","SkinImageWidth","SkinImageHeight"));
        skin.setCapeImageData(image(claims,"CapeData","CapeImageWidth","CapeImageHeight"));
        skin.setGeometryData(decodedText(claims,"SkinGeometryData","{}"));
        skin.setGeometryDataMinEngineVersion(decodedText(claims,"SkinGeometryDataEngineVersion","0.0.0"));
        skin.setAnimationData(decodedText(claims,"SkinAnimationData",""));
        skin.setCapeID(text(claims,"CapeId",""));
        skin.setFullID(text(claims,"FullSkinId",""));
        skin.setArmSize("slim".equalsIgnoreCase(text(claims,"ArmSize","wide"))?ArmSizeType.SLIM:ArmSizeType.WIDE);
        skin.setSkinColor(parseColor(text(claims,"SkinColor","#bfbfbf")));
        skin.setPremium(claims.path("PremiumSkin").asBoolean(false));
        skin.setPersona(claims.path("PersonaSkin").asBoolean(false));
        skin.setPersonaCapeOnClassicSkin(claims.path("CapeOnClassicSkin").asBoolean(false));
        skin.setPrimaryUser(claims.path("IsPrimaryUser").asBoolean(false));
        skin.setOverridesPlayerAppearance(claims.path("OverrideSkin").asBoolean(false));
        skin.setTrustedSkinFlag(TrustedSkinFlag.FALSE);
        skin.setProfileHash("");
        return skin;
    }

    private static SkinImage image(JsonNode claims,String data,String width,String height){
        String encoded=text(claims,data,"");
        int w=claims.path(width).asInt(0),h=claims.path(height).asInt(0);
        if(encoded.isEmpty()&&w==0&&h==0)return new SkinImage(0,0,new byte[0]);
        if(w<1||h<1||w>4096||h>4096)throw new SecurityException("Invalid Bedrock skin image dimensions");
        byte[] bytes;
        try{bytes=Base64.getDecoder().decode(encoded);}catch(IllegalArgumentException e){throw new SecurityException("Invalid base64 Bedrock skin image",e);}
        if(bytes.length>MAX_IMAGE_BYTES)throw new SecurityException("Bedrock skin image exceeds size limit");
        return new SkinImage(w,h,bytes);
    }
    private static String decodedText(JsonNode claims,String field,String fallback){
        String encoded=text(claims,field,"");if(encoded.isEmpty())return fallback;
        try{return new String(Base64.getDecoder().decode(encoded),StandardCharsets.UTF_8);}
        catch(IllegalArgumentException ignored){return encoded;}
    }
    private static String text(JsonNode node,String field,String fallback){
        JsonNode value=node.path(field);return value.isMissingNode()||value.isNull()?fallback:value.asText(fallback);
    }
    private static int parseColor(String color){
        try{return (int)Long.parseLong(color.replace("#",""),16);}catch(RuntimeException ignored){return 0xffbfbfbf;}
    }
}
