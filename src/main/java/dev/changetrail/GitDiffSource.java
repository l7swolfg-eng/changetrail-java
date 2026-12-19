package dev.changetrail;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

public class GitDiffSource implements ChangeSource {

    private static final long TIMEOUT_SECONDS = 10;

    private final String ref;
    private final PrintStream err;

    public GitDiffSource(String ref, PrintStream err) {
        if (ref.isBlank() || ref.startsWith("-")) {
            throw new IllegalArgumentException("Invalid Git ref: " + ref);
        }

        this.ref = ref;
        this.err = err;
    }

    @Override
    public List<Path> getChangedFiles(Path projectRoot) throws IOException {
        Path root = projectRoot.toAbsolutePath().normalize();
        Path mainRoot = root.resolve("src/main/java");
        Path testRoot = root.resolve("src/test/java");

        Set<Path> changedFiles = new LinkedHashSet<>();

        // NUL separators preserve paths containing spaces or newlines.
        for (String name : runDiff(root).split("\0")) {
            if (name.isEmpty()) {
                continue;
            }

            Path file = root.resolve(name).normalize();

            if (!file.toString().endsWith(".java")) {
                err.println("Note: Skipping non-Java file: " + name);
            } else if (!file.startsWith(mainRoot) && !file.startsWith(testRoot)) {
                err.println("Note: Skipping file outside Maven Java source directories: "
                        + name);
            } else {
                changedFiles.add(file);
            }
        }

        return List.copyOf(changedFiles);
    }

    private String runDiff(Path projectRoot) throws IOException {
        // Without this check, Git may fall back to diff --no-index.
        String insideWorkTree = runGit(
                projectRoot,
                List.of("git", "rev-parse", "--is-inside-work-tree"),
                "Git repository check failed"
        );

        if (!insideWorkTree.strip().equals("true")) {
            throw new IOException("Project directory is not inside a Git working tree");
        }

        return runGit(
                projectRoot,
                List.of("git", "diff", "--name-only", "--relative",
                        "--diff-filter=d", "-z", "--merge-base", ref, "--"),
                "Git diff failed for ref '" + ref + "'"
        );
    }

    private String runGit(
            Path projectRoot,
            List<String> command,
            String errorPrefix
    ) throws IOException {
        Path tempDir = Files.createTempDirectory("changetrail-git-");
        Path stdout = tempDir.resolve("stdout");
        Path stderr = tempDir.resolve("stderr");

        try {
            // Redirect both streams so neither can fill a pipe and block Git.
            ProcessBuilder builder = new ProcessBuilder(command)
                    .directory(projectRoot.toFile())
                    .redirectOutput(stdout.toFile())
                    .redirectError(stderr.toFile());

            Process process;

            try {
                process = builder.start();
            } catch (IOException e) {
                throw new IOException(
                        "Could not start Git. Make sure git is installed and on PATH: "
                                + e.getMessage(), e
                );
            }

            try {
                if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                    throw new IOException(
                            errorPrefix + ": timed out after " + TIMEOUT_SECONDS + " seconds"
                    );
                }

                if (process.exitValue() != 0) {
                    String details = Files.readString(stderr).strip();

                    throw new IOException(
                            errorPrefix + ": " + (details.isEmpty()
                                    ? "exit code " + process.exitValue()
                                    : details)
                    );
                }

                return Files.readString(stdout);

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while waiting for Git", e);
            } finally {
                if (process.isAlive()) {
                    process.destroyForcibly();
                }
            }
        } finally {
            Files.deleteIfExists(stdout);
            Files.deleteIfExists(stderr);
            Files.deleteIfExists(tempDir);
        }
    }
}
