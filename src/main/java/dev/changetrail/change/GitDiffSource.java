package dev.changetrail.change;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Finds tracked changes since the merge base of a Git reference and {@code HEAD}.
 */
public class GitDiffSource implements ChangeSource {

    private static final long TIMEOUT_SECONDS = 10;

    private final String ref;

    /**
     * Sets the Git reference used to locate the common ancestor with HEAD.
     *
     * @param ref a branch, tag, or commit name
     * @throws IllegalArgumentException if the reference is blank or starts with a dash
     */
    public GitDiffSource(String ref) {
        if (ref.isBlank() || ref.startsWith("-")) {
            throw new IllegalArgumentException("Invalid Git ref: " + ref);
        }

        this.ref = ref;
    }

    /**
     * Reads tracked changes from the merge base, treating a rename as a deletion and an
     * addition.
     *
     * @param projectRoot the directory to which change paths are relative
     * @return the categorized changes as normalized absolute paths
     * @throws IOException if Git cannot produce a valid diff or the command times out
     */
    @Override
    public ChangeSet getChangedFiles(Path projectRoot) throws IOException {
        Path root = projectRoot.toAbsolutePath().normalize();
        Set<Path> javaFiles = new LinkedHashSet<>();
        Set<Path> otherFiles = new LinkedHashSet<>();
        Set<Path> deletedFiles = new LinkedHashSet<>();

        String diff = runDiff(root);

        if (!diff.isEmpty()) {
            // Status/path pairs preserve deletions and filenames with whitespace.
            String[] entries = diff.split("\0");

            if (entries.length % 2 != 0) {
                throw new IOException("Unexpected Git diff output");
            }

            for (int i = 0; i < entries.length; i += 2) {
                String status = entries[i];
                Path file = root.resolve(entries[i + 1]).normalize();

                if (status.equals("D")) {
                    deletedFiles.add(file);
                } else if (ChangeSet.isAnalyzableJavaFile(root, file)) {
                    javaFiles.add(file);
                } else {
                    otherFiles.add(file);
                }
            }
        }

        return new ChangeSet(
                List.copyOf(javaFiles), List.copyOf(otherFiles), List.copyOf(deletedFiles)
        );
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
                // A rename removes the old path, so treat it as a deletion and an addition.
                List.of("git", "diff", "--name-status", "--relative",
                        "--no-renames", "-z", "--merge-base", ref, "--"),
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
