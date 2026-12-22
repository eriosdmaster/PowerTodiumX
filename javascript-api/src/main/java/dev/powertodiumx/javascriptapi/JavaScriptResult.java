package dev.powertodiumx.javascriptapi;

public record JavaScriptResult(int exitCode, String stdout, String stderr) {
    public boolean isSuccess() {
        return exitCode == 0;
    }
}
