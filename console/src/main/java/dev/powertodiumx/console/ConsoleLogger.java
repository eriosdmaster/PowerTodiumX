package dev.powertodiumx.console;

import dev.powertodiumx.utilities.Preconditions;

import java.io.PrintStream;

public final class ConsoleLogger {
    public enum Level {
        INFO,
        WARNING,
        ERROR
    }

    private static final String RESET = "\u001B[0m";

    private final PrintStream out;
    private final PrintStream err;
    private final boolean ansi;

    public ConsoleLogger(PrintStream out, PrintStream err, boolean ansi) {
        this.out = Preconditions.requireNonNull(out, "out");
        this.err = Preconditions.requireNonNull(err, "err");
        this.ansi = ansi;
    }

    public static ConsoleLogger system() {
        return new ConsoleLogger(System.out, System.err, System.console() != null);
    }

    public void info(String message) {
        log(Level.INFO, message);
    }

    public void warning(String message) {
        log(Level.WARNING, message);
    }

    public void error(String message) {
        log(Level.ERROR, message);
    }

    private void log(Level level, String message) {
        Preconditions.requireNonNull(message, "message");
        String color = ansi ? switch (level) {
            case INFO -> "\u001B[32m";
            case WARNING -> "\u001B[33m";
            case ERROR -> "\u001B[31m";
        } : "";
        PrintStream stream = level == Level.ERROR ? err : out;
        stream.println(color + "[" + level + "] " + message + (ansi ? RESET : ""));
    }
}
