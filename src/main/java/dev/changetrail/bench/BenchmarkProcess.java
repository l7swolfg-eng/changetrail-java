package dev.changetrail.bench;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class BenchmarkProcess {

    private BenchmarkProcess() {
    }

    record Result(int exitCode, String stdout, String stderr) {
    }

    static Result run(Path directory, List<String> command, Duration timeout)
            throws IOException, InterruptedException {
        Path stdout = Files.createTempFile("changetrail-process-", ".out");
        Path stderr = Files.createTempFile("changetrail-process-", ".err");

        try {
            // Redirect both streams so a verbose build cannot fill a subprocess pipe.
            Process process = new ProcessBuilder(command)
                    .directory(directory.toFile())
                    .redirectOutput(stdout.toFile())
                    .redirectError(stderr.toFile())
                    .start();
            try {
                process.getOutputStream().close();
                if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                    throw new IOException("Command timed out after " + timeout + ": " + command);
                }
                return new Result(process.exitValue(),
                        new String(Files.readAllBytes(stdout), StandardCharsets.UTF_8),
                        new String(Files.readAllBytes(stderr), StandardCharsets.UTF_8));
            } finally {
                if (process.isAlive()) {
                    // Stop build subprocesses before the caller restores its mutated file.
                    process.descendants().forEach(ProcessHandle::destroyForcibly);
                    process.destroyForcibly();
                    process.waitFor();
                }
            }
        } finally {
            Files.deleteIfExists(stdout);
            Files.deleteIfExists(stderr);
        }
    }
}
