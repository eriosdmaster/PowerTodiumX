package dev.powertodiumx.phpruntime;

import java.util.Map;

@FunctionalInterface
public interface PhpJavaBridge {
    Object call(String method, Map<String, Object> arguments) throws Exception;
}
