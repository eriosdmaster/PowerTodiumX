package dev.powertodiumx.javascriptapi;

import java.util.Map;

@FunctionalInterface
public interface JavaScriptBridge {
    Object call(String method, Map<String, Object> arguments) throws Exception;
}
