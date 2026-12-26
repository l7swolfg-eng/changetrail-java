package dev.changetrail;

import dev.changetrail.change.ChangeSet;
import dev.changetrail.change.GitDiffSource;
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
    void categorizesDeletedClassesAndSelectsAllRemainingTests() throws Exception {
        initRepo();
        Path deleted = write("src/main/java/Deleted.java", "class Deleted {}");
        Path service = write("src/main/java/Service.java", "class Service {}");
        write("src/test/java/ServiceTest.java", "class ServiceTest { Service value; }");
        write("src/test/java/UnrelatedTest.java", "class UnrelatedTest {}");
        Path deletedTest = write("src/test/java/DeletedTest.java", "class DeletedTest {}");
        startFeatureBranch();

        Files.delete(deleted);
        Files.delete(deletedTest);
        write("src/main/java/Service.java", "class Service { int value; }");

        assertEquals(new ChangeSet(
                List.of(service), List.of(), List.of(deleted, deletedTest)
        ), new GitDiffSource("base").getChangedFiles(tempDir));

        CliResult result = runSince(tempDir, "base", "--format", "surefire");

        assertEquals(0, result.exitCode());
        assertEquals("-Dtest=ServiceTest,UnrelatedTest" + System.lineSeparator(), result.output());
        assertTrue(result.errors().contains("deleted: src/main/java/Deleted.java"));
        assertTrue(result.errors().contains("deleted: src/test/java/DeletedTest.java"));

        CliResult ignored = runSince(tempDir, "base", "--no-fallback", "--format", "surefire");

        assertEquals(0, ignored.exitCode());
        assertEquals("-Dtest=ServiceTest" + System.lineSeparator(), ignored.output());
        assertTrue(ignored.errors().contains("Ignoring change (--no-fallback): deleted: src/main/java/Deleted.java"));
    }

    @Test
    void categorizesOtherFilesAndJavaFilesOutsideMavenSourceDirectories() throws Exception {
        initRepo();
        Path java = write("src/main/java/Service.java", "class Service {}");
        Path pom = write("pom.xml", "<project/>");
        Path other = write("Other.java", "class Other {}");
        startFeatureBranch();

        write("src/main/java/Service.java", "class Service { int value; }");
        write("pom.xml", "<project>changed</project>");
        write("Other.java", "class Other { int value; }");

        assertEquals(new ChangeSet(
                List.of(java), List.of(other, pom), List.of()
        ), new GitDiffSource("base").getChangedFiles(tempDir));

        CliResult result = runSince(tempDir, "base", "--no-fallback");

        assertChangedFiles(result, "src/main/java/Service.java");
        assertTrue(result.errors().contains("Ignoring change (--no-fallback): pom.xml changed"));
        assertTrue(result.errors().contains("Ignoring change (--no-fallback): Other.java changed"));
    }

    @Test
    void treatsRenameAsDeletionAndAddition() throws Exception {
        initRepo();
        Path original = write("src/main/java/Old.java", "class Old {}");
        startFeatureBranch();

        git("mv", "src/main/java/Old.java", "src/main/java/Renamed.java");

        assertEquals(new ChangeSet(
                List.of(tempDir.resolve("src/main/java/Renamed.java")),
                List.of(), List.of(original)
        ), new GitDiffSource("base").getChangedFiles(tempDir));

        CliResult result = runSince(tempDir, "base");
        assertEquals(0, result.exitCode());
        assertTrue(result.output().contains("Running all tests: deleted: src/main/java/Old.java"));
    }

    @Test
    void detectsStagedDeletionEvenIfFileWasRecreatedUntracked() throws Exception {
        initRepo();
        Path deleted = write("src/main/java/Old.java", "class Old {}");
        startFeatureBranch();

        git("rm", "src/main/java/Old.java");
        write("src/main/java/Old.java", "class Old {}");

        assertEquals(new ChangeSet(List.of(), List.of(), List.of(deleted)),
                new GitDiffSource("base").getChangedFiles(tempDir));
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
        assertEquals(new ChangeSet(List.of(service), List.of(), List.of()),
                new GitDiffSource("base").getChangedFiles(projectRoot));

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
    void readmeOnlyChangeDoesNotRunTests() throws Exception {
        initRepo();
        write("README.md", "Original");
        write("src/test/java/UnrelatedTest.java", "class UnrelatedTest {}");
        startFeatureBranch();

        write("README.md", "Changed");

        CliResult result = runSince(tempDir, "base", "--format", "surefire");

        assertEquals(0, result.exitCode());
        assertEquals("", result.output());
        assertTrue(result.errors().contains("Note: Ignoring file: README.md"));
    }

    @Test
    void deletedDocumentationDoesNotTriggerFallback() throws Exception {
        initRepo();
        Path doc = write("docs/guide.txt", "Original");
        write("src/test/java/UnrelatedTest.java", "class UnrelatedTest {}");
        startFeatureBranch();

        Files.delete(doc);

        CliResult result = runSince(tempDir, "base", "--format", "json");

        assertEquals(0, result.exitCode());
        assertTrue(result.output().contains("\"runAll\": false"));
        assertTrue(result.output().contains("\"affectedTests\": []"));
        assertTrue(result.output().contains("\"ignoredFiles\": [\"docs/guide.txt\"]"));
        assertTrue(result.errors().contains("Note: Ignoring file: docs/guide.txt"));
    }

    @Test
    void stillFallsBackWhenOnlyNonIgnoredNonJavaFilesChanged() throws Exception {
        initRepo();
        write("pom.xml", "Original");
        startFeatureBranch();

        write("pom.xml", "Changed");

        CliResult result = runSince(tempDir, "base");

        assertEquals(0, result.exitCode());
        assertTrue(result.output().contains("Running all tests: pom.xml changed"));
        assertEquals("", result.errors());
    }

    @Test
    void keepsGitSkipNotesOffMachineReadableStdout() throws Exception {
        initRepo();
        write("src/main/java/com/shop/Service.java", "package com.shop;\nclass Service {}");
        write("src/test/java/com/shop/ServiceTest.java",
                "package com.shop;\nclass ServiceTest { Service service; }");
        write("pom.xml", "Original");
        startFeatureBranch();

        write("src/main/java/com/shop/Service.java",
                "package com.shop;\nclass Service { int value; }");
        write("pom.xml", "Changed");

        CliResult surefire = runSince(tempDir, "base", "--no-fallback", "--format", "surefire");
        assertEquals(0, surefire.exitCode());
        assertEquals("-Dtest=com.shop.ServiceTest" + System.lineSeparator(), surefire.output());
        assertTrue(surefire.errors().contains("Note: Ignoring change (--no-fallback): pom.xml changed"));

        CliResult json = runSince(tempDir, "base", "--no-fallback", "--format", "json");
        assertEquals(0, json.exitCode());
        assertEquals(List.of(
                "{",
                "  \"changedFiles\": [\"src/main/java/com/shop/Service.java\"],",
                "  \"affectedFiles\": [\"src/test/java/com/shop/ServiceTest.java\"],",
                "  \"affectedTests\": [\"src/test/java/com/shop/ServiceTest.java\"],",
                "  \"resolver\": \"javaparser\",",
                "  \"runAll\": false,",
                "  \"fallbackReasons\": [],",
                "  \"ignoredFiles\": [\"pom.xml\"]",
                "}"
        ), json.output().lines().toList());
        assertTrue(json.errors().contains("Note: Ignoring change (--no-fallback): pom.xml changed"));
    }

    @Test
    void machineFormatsHandleOnlyNonJavaChanges() throws Exception {
        initRepo();
        write("pom.xml", "Original");
        startFeatureBranch();
        write("pom.xml", "Changed");

        CliResult surefire = runSince(tempDir, "base", "--no-fallback", "--format", "surefire");
        assertEquals(0, surefire.exitCode());
        assertEquals("", surefire.output());
        assertTrue(surefire.errors().contains("Note: Ignoring change (--no-fallback): pom.xml changed"));

        CliResult json = runSince(tempDir, "base", "--no-fallback", "--format", "json");
        assertEquals(0, json.exitCode());
        assertEquals(List.of(
                "{",
                "  \"changedFiles\": [],",
                "  \"affectedFiles\": [],",
                "  \"affectedTests\": [],",
                "  \"resolver\": \"javaparser\",",
                "  \"runAll\": false,",
                "  \"fallbackReasons\": [],",
                "  \"ignoredFiles\": [\"pom.xml\"]",
                "}"
        ), json.output().lines().toList());
        assertTrue(json.errors().contains("Note: Ignoring change (--no-fallback): pom.xml changed"));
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
