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
                    + System.lineSeparator()
                    + "       ChangeTrail <project-directory> --since <ref>";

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
    void reportsNonJavaFile() throws IOException {
        Path file = Files.createFile(tempDir.resolve("pom.xml"));

        assertCliError(
                "Error: Invalid Java file: pom.xml",
                tempDir.toString(),
                file.toString()
        );
    }

    @Test
    void reportsJavaFileOutsideMavenSourceDirectories() throws IOException {
        Path projectRoot = Files.createDirectory(tempDir.resolve("project"));
        Path file = Files.createFile(tempDir.resolve("Outside.java"));

        assertCliError(
                "Error: Changed file must be inside a Maven Java source directory: "
                        + projectRoot.relativize(file),
                projectRoot.toString(),
                file.toString()
        );
    }

    @Test
    void reportsUsageWhenNoChangedFileIsProvided() {
        assertCliError(
                USAGE,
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
        assertCliError(USAGE, tempDir.toString(), "--since");
    }

    @Test
    void rejectsSinceFollowedByExplicitFile() {
        assertCliError(
                USAGE, tempDir.toString(), "--since", "main", "Service.java"
        );
    }

    @Test
    void rejectsExplicitFileFollowedBySince() {
        assertCliError(
                USAGE, tempDir.toString(), "Service.java", "--since", "main"
        );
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
