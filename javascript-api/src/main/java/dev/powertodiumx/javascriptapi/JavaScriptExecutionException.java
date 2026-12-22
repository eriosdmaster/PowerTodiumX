package dev.powertodiumx.javascriptapi;

public final class JavaScriptExecutionException extends RuntimeException {
    public JavaScriptExecutionException(String message) {
        super(message);
    }

    public JavaScriptExecutionException(String message, Throwable cause) {
        super(message, cause);
    }
}
