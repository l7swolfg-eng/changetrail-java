package dev.changetrail;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ChangedFileValidationTest {

    private static final String USAGE =
            "Usage: ChangeTrail <project-directory> <changed-file> [<changed-file>...]"
                    + " [--resolver regex|javaparser] [--format text|surefire|json] [--no-fallback] [--ignore <glob>]..."
                    + System.lineSeparator()
                    + "       ChangeTrail <project-directory> --since <ref>"
                    + " [--resolver regex|javaparser] [--format text|surefire|json] [--no-fallback] [--ignore <glob>]..."
                    + System.lineSeparator()
                    + "       --resolver may appear anywhere after the project directory"
                    + " (default: javaparser)"
                    + System.lineSeparator()
                    + "       --format may appear anywhere after the project directory"
                    + " (default: text)"
                    + System.lineSeparator()
                    + "       --no-fallback ignores other and deleted files"
                    + System.lineSeparator()
                    + "       --ignore <glob> adds a project-relative ignore pattern (repeatable)";

    @TempDir
    Path tempDir;

    @Test
    void reportsMissingFileAfterValidFile() throws IOException {
        Path sourceRoot = Files.createDirectories(
                tempDir.resolve("src/main/java")
        );
        Path validFile = Files.createFile(
                sourceRoot.resolve("Service.java")
        );
        Path missingFile = sourceRoot.resolve("Missing.java");

        assertCliError(
                "Error: Invalid Java file: " + tempDir.relativize(missingFile),
                tempDir.toString(),
                validFile.toString(),
                missingFile.toString()
        );
    }

    @Test
    void reportsMissingNonJavaFile() {
        assertCliError(
                "Error: Invalid file: pom.xml",
                tempDir.toString(), "pom.xml"
        );
    }

    @Test
    void rejectsMissingFileEvenWithNoFallback() {
        assertCliError(
                "Error: Invalid file: pom.xml",
                tempDir.toString(), "pom.xml", "--no-fallback"
        );
    }

    @Test
    void rejectsDirectoryInsteadOfFile() throws IOException {
        Files.createDirectory(tempDir.resolve("resources"));

        assertCliError(
                "Error: Invalid file: resources",
                tempDir.toString(), "resources"
        );
    }

    @Test
    void reportsUsageWhenNoChangedFileIsProvided() {
        assertUsageError(
                "Project directory and change source required",
                tempDir.toString()
        );
    }

    @Test
    void reportsInvalidProjectDirectory() {
        assertCliError(
                "Error: Invalid project directory",
                tempDir.resolve("missing-project").toString(),
                "Service.java"
        );
    }

    @Test
    void rejectsSinceWithoutRef() {
        assertUsageError("Missing value for --since", tempDir.toString(), "--since");
    }

    @Test
    void rejectsSinceFollowedByExplicitFile() {
        assertUsageError(
                "Cannot combine --since with changed files",
                tempDir.toString(), "--since", "main", "Service.java"
        );
    }

    @Test
    void rejectsExplicitFileFollowedBySince() {
        assertUsageError(
                "Cannot combine --since with changed files",
                tempDir.toString(), "Service.java", "--since", "main"
        );
    }

    @Test
    void rejectsUnknownResolver() {
        assertUsageError(
                "Unknown resolver: unknown",
                tempDir.toString(), "Service.java", "--resolver", "unknown"
        );
    }

    @Test
    void rejectsUnknownFormat() {
        assertUsageError(
                "Unknown format: unknown",
                tempDir.toString(), "Service.java", "--format", "unknown"
        );
    }

    @Test
    void rejectsMissingIgnorePattern() {
        assertUsageError("Missing value for --ignore", tempDir.toString(),
                "README.md", "--ignore");
    }

    @Test
    void rejectsInvalidIgnorePattern() {
        assertUsageError("Invalid ignore glob: [", tempDir.toString(),
                "README.md", "--ignore", "[");
    }

    @Test
    void rejectsMissingExplicitFileEvenWhenItMatchesIgnoreRules() {
        assertCliError("Error: Invalid file: README.md", tempDir.toString(), "README.md");
        assertCliError("Error: Invalid file: config.yml", tempDir.toString(),
                "config.yml", "--ignore", "*.yml");
    }

    private void assertUsageError(String message, String... args) {
        assertCliError("Error: " + message + System.lineSeparator() + USAGE, args);
    }

    private void assertCliError(
            String expectedMessage,
            String... args
    ) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();

        try (PrintStream out = new PrintStream(output, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errors, true, StandardCharsets.UTF_8)) {

            int exitCode = Main.run(args, out, err);

            assertEquals(1, exitCode);
        }

        assertEquals("", output.toString(StandardCharsets.UTF_8));
        assertEquals(expectedMessage, errors.toString(StandardCharsets.UTF_8).strip());
    }
}
