package dev.powertodiumx.phpruntime;

public final class PhpExecutionException extends RuntimeException {
    public PhpExecutionException(String message) {
        super(message);
    }

    public PhpExecutionException(String message, Throwable cause) {
        super(message, cause);
    }
}
