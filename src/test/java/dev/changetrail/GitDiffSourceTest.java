package dev.changetrail;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class GitDiffSourceTest {

    @TempDir
    Path tempDir;

    @BeforeEach
    void requireGit() throws InterruptedException {
        try {
            Process process = new ProcessBuilder("git", "--version")
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();

            try {
                assumeTrue(process.waitFor(5, TimeUnit.SECONDS), "Git did not respond");
                assumeTrue(process.exitValue() == 0, "Git is unavailable");
            } finally {
                if (process.isAlive()) {
                    process.destroyForcibly();
                }
            }
        } catch (IOException e) {
            assumeTrue(false, "Git is not installed");
        }
    }

    @Test
    void findsCommittedChangeSinceMergeBase() throws Exception {
        initRepo();
        write("src/main/java/First.java", "class First {}");
        write("src/main/java/Second.java", "class Second {}");
        startFeatureBranch();

        write("src/main/java/First.java", "class First { int value; }");
        commit("Change First on feature");

        git("checkout", "base");
        write("src/main/java/Second.java", "class Second { int value; }");
        commit("Change Second on base");
        git("checkout", "feature");

        CliResult result = runSince(tempDir, "base");

        assertChangedFiles(result, "src/main/java/First.java");
        assertFalse(result.output().contains("Second.java"));
        assertEquals("", result.errors());
    }

    @Test
    void findsStagedAndUnstagedChanges() throws Exception {
        initRepo();
        write("src/main/java/Service.java", "class Service {}");
        startFeatureBranch();

        write("src/main/java/Service.java", "class Service { int value; }");
        write("src/test/java/with space/ServiceTest.java", "class ServiceTest {}");
        git("add", "src/test/java/with space/ServiceTest.java");

        CliResult result = runSince(tempDir, "base");

        assertChangedFiles(
                result,
                "src/main/java/Service.java",
                "src/test/java/with space/ServiceTest.java"
        );
        assertTrue(result.output().contains("Total affected tests: 1"));
        assertEquals("", result.errors());
    }

    @Test
    void excludesDeletedFiles() throws Exception {
        initRepo();
        Path deleted = write("src/main/java/Deleted.java", "class Deleted {}");
        write("src/main/java/Service.java", "class Service {}");
        startFeatureBranch();

        Files.delete(deleted);
        write("src/main/java/Service.java", "class Service { int value; }");

        CliResult result = runSince(tempDir, "base");

        assertChangedFiles(result, "src/main/java/Service.java");
        assertFalse(result.output().contains("Deleted.java"));
        assertEquals("", result.errors());
    }

    @Test
    void skipsNonJavaFilesAndFilesOutsideMavenSourceDirectories() throws Exception {
        initRepo();
        write("src/main/java/Service.java", "class Service {}");
        write("pom.xml", "<project/>");
        write("Other.java", "class Other {}");
        startFeatureBranch();

        write("src/main/java/Service.java", "class Service { int value; }");
        write("pom.xml", "<project>changed</project>");
        write("Other.java", "class Other { int value; }");

        CliResult result = runSince(tempDir, "base");

        assertChangedFiles(result, "src/main/java/Service.java");
        assertTrue(result.errors().contains("Note: Skipping non-Java file: pom.xml"));
        assertTrue(result.errors().contains(
                "Note: Skipping file outside Maven Java source directories: Other.java"
        ));
    }

    @Test
    void findsPathsRelativeToProjectSubfolder() throws Exception {
        initRepo();
        Path service = write("app/src/main/java/Service.java", "class Service {}");
        write("other/src/main/java/Other.java", "class Other {}");
        startFeatureBranch();

        write("app/src/main/java/Service.java", "class Service { int value; }");
        write("other/src/main/java/Other.java", "class Other { int value; }");

        Path projectRoot = tempDir.resolve("app");
        ByteArrayOutputStream errors = new ByteArrayOutputStream();

        try (PrintStream err = new PrintStream(errors, true, StandardCharsets.UTF_8)) {
            ChangeSource source = new GitDiffSource("base", err);
            assertEquals(List.of(service), source.getChangedFiles(projectRoot));
        }

        assertEquals("", errors.toString(StandardCharsets.UTF_8));

        CliResult result = runSince(projectRoot, "base");

        assertChangedFiles(result, "src/main/java/Service.java");
        assertFalse(result.output().contains("app/src"));
        assertFalse(result.output().contains("Other.java"));
        assertEquals("", result.errors());
    }

    @Test
    void reportsUnknownRefWithGitError() throws Exception {
        initRepo();
        write("src/main/java/Service.java", "class Service {}");
        startFeatureBranch();

        CliResult result = runSince(tempDir, "missing-ref");

        assertEquals(1, result.exitCode());
        assertEquals("", result.output());

        String prefix = "Error: Git diff failed for ref 'missing-ref': ";
        assertTrue(result.errors().startsWith(prefix));
        assertFalse(result.errors().substring(prefix.length()).isBlank());
    }

    @Test
    void reportsNotAGitRepository() {
        CliResult result = runSince(tempDir, "HEAD");

        assertEquals(1, result.exitCode());
        assertEquals("", result.output());
        String prefix = "Error: Git repository check failed: ";
        assertTrue(result.errors().startsWith(prefix));
        assertFalse(result.errors().substring(prefix.length()).isBlank());
    }

    @Test
    void succeedsWhenNoFilesChanged() throws Exception {
        initRepo();
        write("src/main/java/Service.java", "class Service {}");
        startFeatureBranch();

        CliResult result = runSince(tempDir, "base");

        assertEquals(0, result.exitCode());
        assertEquals("No Java files changed.", result.output().strip());
        assertEquals("", result.errors());
    }

    @Test
    void succeedsWhenOnlyNonJavaFilesChanged() throws Exception {
        initRepo();
        write("README.md", "Original");
        startFeatureBranch();

        write("README.md", "Changed");

        CliResult result = runSince(tempDir, "base");

        assertEquals(0, result.exitCode());
        assertEquals("No Java files changed.", result.output().strip());
        assertTrue(result.errors().contains("Note: Skipping non-Java file: README.md"));
    }

    @Test
    void keepsGitSkipNotesOffMachineReadableStdout() throws Exception {
        initRepo();
        write("src/main/java/com/shop/Service.java", "package com.shop;\nclass Service {}");
        write("src/test/java/com/shop/ServiceTest.java",
                "package com.shop;\nclass ServiceTest { Service service; }");
        write("README.md", "Original");
        startFeatureBranch();

        write("src/main/java/com/shop/Service.java",
                "package com.shop;\nclass Service { int value; }");
        write("README.md", "Changed");

        CliResult surefire = runSince(tempDir, "base", "--format", "surefire");
        assertEquals(0, surefire.exitCode());
        assertEquals("-Dtest=com.shop.ServiceTest" + System.lineSeparator(), surefire.output());
        assertTrue(surefire.errors().contains("Note: Skipping non-Java file: README.md"));

        CliResult json = runSince(tempDir, "base", "--format", "json");
        assertEquals(0, json.exitCode());
        assertEquals(List.of(
                "{",
                "  \"changedFiles\": [\"src/main/java/com/shop/Service.java\"],",
                "  \"affectedFiles\": [\"src/test/java/com/shop/ServiceTest.java\"],",
                "  \"affectedTests\": [\"src/test/java/com/shop/ServiceTest.java\"],",
                "  \"resolver\": \"javaparser\"",
                "}"
        ), json.output().lines().toList());
        assertTrue(json.errors().contains("Note: Skipping non-Java file: README.md"));
    }

    @Test
    void machineFormatsHandleOnlyNonJavaChanges() throws Exception {
        initRepo();
        write("README.md", "Original");
        startFeatureBranch();
        write("README.md", "Changed");

        CliResult surefire = runSince(tempDir, "base", "--format", "surefire");
        assertEquals(0, surefire.exitCode());
        assertEquals("", surefire.output());
        assertTrue(surefire.errors().contains("Note: Skipping non-Java file: README.md"));

        CliResult json = runSince(tempDir, "base", "--format", "json");
        assertEquals(0, json.exitCode());
        assertEquals(List.of(
                "{",
                "  \"changedFiles\": [],",
                "  \"affectedFiles\": [],",
                "  \"affectedTests\": [],",
                "  \"resolver\": \"javaparser\"",
                "}"
        ), json.output().lines().toList());
        assertTrue(json.errors().contains("Note: Skipping non-Java file: README.md"));
    }

    private void initRepo() throws Exception {
        git("init", "-b", "base");
        git("config", "user.name", "ChangeTrail Test");
        git("config", "user.email", "changetrail@example.com");
        git("config", "commit.gpgsign", "false");
    }

    private void startFeatureBranch() throws Exception {
        commit("Initial commit");
        git("checkout", "-b", "feature");
    }

    private void commit(String message) throws Exception {
        git("add", "-A");
        git("commit", "-m", message);
    }

    private Path write(String relativePath, String contents) throws IOException {
        Path file = tempDir.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, contents);
        return file;
    }

    private void git(String... args) throws Exception {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.addAll(List.of(args));

        Process process = new ProcessBuilder(command)
                .directory(tempDir.toFile())
                .redirectErrorStream(true)
                .start();

        try {
            assertTrue(process.waitFor(10, TimeUnit.SECONDS), "Git command timed out");

            String output = new String(
                    process.getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8
            );

            assertEquals(0, process.exitValue(), output);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    private CliResult runSince(Path projectRoot, String ref, String... extraArgs) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        int exitCode;
        List<String> args = new ArrayList<>(List.of(projectRoot.toString(), "--since", ref));
        args.addAll(List.of(extraArgs));

        try (PrintStream out = new PrintStream(output, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errors, true, StandardCharsets.UTF_8)) {

            exitCode = Main.run(
                    args.toArray(String[]::new),
                    out, err
            );
        }

        return new CliResult(
                exitCode,
                output.toString(StandardCharsets.UTF_8),
                errors.toString(StandardCharsets.UTF_8)
        );
    }

    private void assertChangedFiles(CliResult result, String... files) {
        assertEquals(0, result.exitCode(), result.errors());

        List<String> lines = result.output().lines().toList();
        int heading = lines.indexOf(files.length == 1 ? "Changed file:" : "Changed files:");
        assertTrue(heading >= 0);

        List<String> expected = new ArrayList<>();
        for (String file : files) {
            expected.add("  " + Path.of(file));
        }

        assertEquals(expected, lines.subList(heading + 1, heading + 1 + files.length));
        assertEquals("", lines.get(heading + 1 + files.length));
    }

    private record CliResult(int exitCode, String output, String errors) {
    }
}
