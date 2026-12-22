package dev.powertodiumx.phpruntime;

public record PhpResult(int exitCode, String stdout, String stderr) {
    public boolean isSuccess() {
        return exitCode == 0;
    }

    public PhpResult requireSuccess() {
        if (!isSuccess()) {
            throw new PhpExecutionException("PHP exited with code " + exitCode + ": " + stderr);
        }
        return this;
    }
}
