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

import static org.junit.jupiter.api.Assertions.*;

class FallbackIntegrationTest {

    private static final String SERVICE = "src/main/java/com/shop/Service.java";
    private static final String SERVICE_TEST = "src/test/java/com/shop/ServiceTest.java";
    private static final String UNRELATED_TEST = "src/test/java/com/shop/UnrelatedTest.java";
    private static final String RESOURCE = "src/main/resources/config.properties";
    private static final String ALL_TESTS = "-Dtest=com.shop.ServiceTest,com.shop.UnrelatedTest";

    @TempDir
    Path tempDir;

    @BeforeEach
    void createProject() throws IOException {
        write(SERVICE, "package com.shop;\nclass Service {}");
        write(SERVICE_TEST, "package com.shop;\nclass ServiceTest { Service service; }");
        write(UNRELATED_TEST, "package com.shop;\nclass UnrelatedTest {}");
        write("pom.xml", "<project/>");
        write("README.md", "Documentation");
        write("ci.yml", "build: true");
        write("config/nested/pipeline.yml", "build: true");
        write("src/main/resources/README.md", "Application resource");
        write(RESOURCE, "enabled=true");
        write("Outside.java", "class Outside {}");
    }

    @Test
    void pomChangeSelectsAllTestsWithReasonInText() {
        CliResult result = run("pom.xml");

        assertEquals(0, result.exitCode());
        assertTrue(result.output().contains("Running all tests: pom.xml changed"));
        assertTrue(result.output().contains(Path.of(SERVICE_TEST).toString()));
        assertTrue(result.output().contains(Path.of(UNRELATED_TEST).toString()));
        assertTrue(result.output().contains("Total affected tests: 2"));
        assertEquals("", result.errors());
    }

    @Test
    void resourceChangeSelectsAllTestsInSurefireMode() {
        CliResult result = run(RESOURCE, "--format", "surefire");

        assertEquals(0, result.exitCode());
        assertEquals(ALL_TESTS + System.lineSeparator(), result.output());
        assertTrue(result.errors().contains("Running all tests: " + RESOURCE + " changed"));
    }

    @Test
    void javaFileOutsideSourceRootsTriggersFallback() {
        CliResult result = run("Outside.java", "--format", "surefire");

        assertEquals(0, result.exitCode());
        assertEquals(ALL_TESTS + System.lineSeparator(), result.output());
        assertTrue(result.errors().contains("Outside.java changed"));
    }

    @Test
    void mixedChangesReportAllReasonsAndAllTestsInJson() {
        CliResult result = run(SERVICE, "pom.xml", RESOURCE, "--format", "json");

        assertEquals(0, result.exitCode());
        assertEquals(List.of(
                "{",
                "  \"changedFiles\": [\"" + SERVICE + "\", \"pom.xml\", \"" + RESOURCE + "\"],",
                "  \"affectedFiles\": [\"" + SERVICE_TEST + "\", \"" + UNRELATED_TEST + "\"],",
                "  \"affectedTests\": [\"" + SERVICE_TEST + "\", \"" + UNRELATED_TEST + "\"],",
                "  \"resolver\": \"javaparser\",",
                "  \"runAll\": true,",
                "  \"fallbackReasons\": [\"pom.xml changed\", \"" + RESOURCE + " changed\"],",
                "  \"ignoredFiles\": []",
                "}"
        ), result.output().lines().toList());
        assertEquals("", result.errors());
    }

    @Test
    void noFallbackIgnoresOtherFilesAndAnalyzesJavaChangesOnly() {
        CliResult result = run(SERVICE, "pom.xml", RESOURCE, "Outside.java",
                "--no-fallback", "--format", "surefire");

        assertEquals(0, result.exitCode());
        assertEquals("-Dtest=com.shop.ServiceTest" + System.lineSeparator(), result.output());
        assertTrue(result.errors().contains("Ignoring change (--no-fallback): pom.xml changed"));
        assertTrue(result.errors().contains("Ignoring change (--no-fallback): " + RESOURCE + " changed"));
        assertTrue(result.errors().contains("Ignoring change (--no-fallback): Outside.java changed"));
    }

    @Test
    void noFallbackWithOnlyOtherFilesProducesEmptySelection() {
        CliResult result = run("pom.xml", "--no-fallback", "--format", "surefire");

        assertEquals(0, result.exitCode());
        assertEquals("", result.output());
        assertTrue(result.errors().contains("Ignoring change (--no-fallback): pom.xml changed"));
    }

    @Test
    void directlyChangedTestsAppearOnlyOnceDuringFallback() {
        CliResult result = run(SERVICE_TEST, "pom.xml", "--format", "surefire");

        assertEquals(0, result.exitCode());
        assertEquals(ALL_TESTS + System.lineSeparator(), result.output());
    }

    @Test
    void fallbackDoesNotRequireProductionSourcesOrAnExistingTestDirectory() throws IOException {
        Path emptyProject = Files.createDirectory(tempDir.resolve("empty-project"));
        Files.createFile(emptyProject.resolve("pom.xml"));

        CliResult result = runAt(emptyProject, "pom.xml", "--format", "surefire");

        assertEquals(0, result.exitCode());
        assertEquals("-Dtest=*" + System.lineSeparator(), result.output());
        assertTrue(result.errors().contains("Running all tests: pom.xml changed"));
    }

    @Test
    void readmeOnlyChangeIsIgnoredInTextSurefireAndJson() {
        CliResult text = run("README.md", "--format", "text");
        assertEquals(0, text.exitCode());
        assertEquals("No Java files changed.", text.output().strip());
        assertTrue(text.errors().contains("Note: Ignoring file: README.md"));

        CliResult surefire = run("README.md", "--format", "surefire");
        assertEquals(0, surefire.exitCode());
        assertEquals("", surefire.output());
        assertTrue(surefire.errors().contains("Note: Ignoring file: README.md"));

        CliResult json = run("README.md", "--format", "json");
        assertEquals(0, json.exitCode());
        assertEquals(List.of(
                "{",
                "  \"changedFiles\": [],",
                "  \"affectedFiles\": [],",
                "  \"affectedTests\": [],",
                "  \"resolver\": \"javaparser\",",
                "  \"runAll\": false,",
                "  \"fallbackReasons\": [],",
                "  \"ignoredFiles\": [\"README.md\"]",
                "}"
        ), json.output().lines().toList());
    }

    @Test
    void readmeAndPomStillRunAllTests() {
        CliResult result = run("README.md", "pom.xml", "--format", "json");

        assertEquals(0, result.exitCode());
        assertEquals(List.of(
                "{",
                "  \"changedFiles\": [\"pom.xml\"],",
                "  \"affectedFiles\": [\"" + SERVICE_TEST + "\", \"" + UNRELATED_TEST + "\"],",
                "  \"affectedTests\": [\"" + SERVICE_TEST + "\", \"" + UNRELATED_TEST + "\"],",
                "  \"resolver\": \"javaparser\",",
                "  \"runAll\": true,",
                "  \"fallbackReasons\": [\"pom.xml changed\"],",
                "  \"ignoredFiles\": [\"README.md\"]",
                "}"
        ), result.output().lines().toList());
        assertTrue(result.errors().contains("Note: Ignoring file: README.md"));
    }

    @Test
    void markdownResourceStillTriggersFallback() {
        CliResult result = run("src/main/resources/README.md", "--format", "surefire");

        assertEquals(0, result.exitCode());
        assertEquals(ALL_TESTS + System.lineSeparator(), result.output());
        assertTrue(result.errors().contains("src/main/resources/README.md changed"));
        assertFalse(result.errors().contains("Ignoring file"));
    }

    @Test
    void extraGlobsAreRepeatableAndMatchProjectRelativePaths() {
        CliResult withoutIgnore = run("ci.yml", "--format", "surefire");
        assertEquals(ALL_TESTS + System.lineSeparator(), withoutIgnore.output());

        CliResult result = run("ci.yml", "config/nested/pipeline.yml", "--ignore", "*.yml",
                "--format", "json", "--ignore", "config/**/*.yml");

        assertEquals(0, result.exitCode());
        assertTrue(result.output().contains("\"runAll\": false"));
        assertTrue(result.output().contains("\"affectedTests\": []"));
        assertTrue(result.output().contains(
                "\"ignoredFiles\": [\"ci.yml\", \"config/nested/pipeline.yml\"]"));
        assertTrue(result.errors().contains("Note: Ignoring file: ci.yml"));
        assertTrue(result.errors().contains("Note: Ignoring file: config/nested/pipeline.yml"));
    }

    @Test
    void ignorePatternsRemoveChangeSeedsButNotOtherAffectedTests() {
        CliResult result = run(SERVICE, SERVICE_TEST, "--ignore", SERVICE_TEST,
                "--format", "surefire");

        assertEquals(0, result.exitCode());
        // The ignored test is still affected transitively by the service change.
        assertEquals("-Dtest=com.shop.ServiceTest" + System.lineSeparator(), result.output());
        assertTrue(result.errors().contains("Note: Ignoring file: " + SERVICE_TEST));
    }

    @Test
    void noFallbackReportsSkippedFilesAlongsidePatternIgnoredFiles() {
        CliResult result = run("README.md", "pom.xml", "--no-fallback", "--format", "json");

        assertEquals(0, result.exitCode());
        assertTrue(result.output().contains("\"runAll\": false"));
        assertTrue(result.output().contains("\"ignoredFiles\": [\"README.md\", \"pom.xml\"]"));
        assertTrue(result.errors().contains("Note: Ignoring file: README.md"));
        assertTrue(result.errors().contains("Note: Ignoring change (--no-fallback): pom.xml changed"));
    }

    private void write(String name, String contents) throws IOException {
        Path file = tempDir.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, contents);
    }

    private CliResult run(String... arguments) {
        return runAt(tempDir, arguments);
    }

    private CliResult runAt(Path root, String... arguments) {
        List<String> args = new ArrayList<>();
        args.add(root.toString());
        args.addAll(List.of(arguments));

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        int exitCode;

        try (PrintStream out = new PrintStream(output, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errors, true, StandardCharsets.UTF_8)) {
            exitCode = Main.run(args.toArray(String[]::new), out, err);
        }

        return new CliResult(exitCode, output.toString(StandardCharsets.UTF_8),
                errors.toString(StandardCharsets.UTF_8));
    }

    private record CliResult(int exitCode, String output, String errors) {
    }
}
