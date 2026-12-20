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

class ResolverSelectionIntegrationTest {

    private static final String CHANGED_FILE = "src/main/java/types/Widget.java";
    private static final String TEST_FILE = "src/test/java/client/WidgetTest.java";

    @TempDir
    Path tempDir;

    @BeforeEach
    void createProject() throws IOException {
        Path widget = tempDir.resolve(CHANGED_FILE);
        Path test = tempDir.resolve(TEST_FILE);

        Files.createDirectories(widget.getParent());
        Files.createDirectories(test.getParent());

        Files.writeString(widget, """
                package types;

                public class Widget {}
                """);

        // Only the JavaParser resolver recognizes this wildcard import.
        Files.writeString(test, """
                package client;

                import types.*;

                public class WidgetTest {
                    Widget value;
                }
                """);
    }

    @Test
    void defaultsToJavaParser() {
        String output = run(CHANGED_FILE);

        assertTrue(output.contains(Path.of(TEST_FILE).toString()));
        assertTrue(output.contains("Total affected tests: 1"));
    }

    @Test
    void acceptsExplicitJavaParserSelection() {
        String output = run("--resolver", "javaparser", CHANGED_FILE);

        assertTrue(output.contains(Path.of(TEST_FILE).toString()));
        assertTrue(output.contains("Total affected tests: 1"));
    }

    @Test
    void usesRegexWhenSelected() {
        String output = run(CHANGED_FILE, "--resolver", "regex");

        assertFalse(output.contains(Path.of(TEST_FILE).toString()));
        assertTrue(output.contains("Total affected tests: 0"));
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
