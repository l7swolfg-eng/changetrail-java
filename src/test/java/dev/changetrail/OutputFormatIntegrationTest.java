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

class OutputFormatIntegrationTest {

    private static final String SERVICE = "src/main/java/com/shop/Service.java";
    private static final String UNRELATED = "src/main/java/com/shop/Unrelated.java";
    private static final String TEST = "src/test/java/com/shop/ServiceTest.java";

    @TempDir
    Path tempDir;

    @BeforeEach
    void createProject() throws IOException {
        write(SERVICE, "package com.shop;\npublic class Service {}");
        write(UNRELATED, "package com.shop;\npublic class Unrelated {}");
        write(TEST, "package com.shop;\npublic class ServiceTest { Service service; }");
    }

    @Test
    void surefireIncludesAffectedAndDirectlyChangedTestsWithoutDuplicates() {
        assertEquals("-Dtest=com.shop.ServiceTest" + System.lineSeparator(),
                run(SERVICE, "--format", "surefire"));
        assertEquals("-Dtest=com.shop.ServiceTest" + System.lineSeparator(),
                run(SERVICE, TEST, "--format", "surefire"));
    }

    @Test
    void surefireExitsSuccessfullyWithNoOutputWhenNoTestsAreAffected() {
        assertEquals("", run(UNRELATED, "--format", "surefire"));
    }

    @Test
    void jsonReportsTheSameAnalysisAndTheSelectedResolver() {
        assertEquals(List.of(
                "{",
                "  \"changedFiles\": [\"" + SERVICE + "\"],",
                "  \"affectedFiles\": [\"" + TEST + "\"],",
                "  \"affectedTests\": [\"" + TEST + "\"],",
                "  \"resolver\": \"regex\",",
                "  \"runAll\": false,",
                "  \"fallbackReasons\": [],",
                "  \"ignoredFiles\": []",
                "}"
        ), run("--format", "json", SERVICE, "--resolver", "regex").lines().toList());
    }

    private void write(String name, String contents) throws IOException {
        Path file = tempDir.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, contents);
    }

    private String run(String... arguments) {
        List<String> args = new ArrayList<>();
        args.add(tempDir.toString());
        args.addAll(List.of(arguments));

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();

        try (PrintStream out = new PrintStream(output, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errors, true, StandardCharsets.UTF_8)) {

            int exitCode = Main.run(args.toArray(String[]::new), out, err);

            assertEquals(0, exitCode, errors.toString(StandardCharsets.UTF_8));
        }

        assertEquals("", errors.toString(StandardCharsets.UTF_8));
        return output.toString(StandardCharsets.UTF_8);
    }
}
