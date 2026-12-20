package dev.changetrail;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class OutputFormatterTest {

    private static final Path SERVICE = Path.of("src/main/java/com/shop/Service.java");
    private static final Path ORDER = Path.of("src/main/java/com/shop/Order.java");
    private static final Path TEST = Path.of("src/test/java/com/shop/OrderTest.java");

    @Test
    void textPreservesTheExistingReport() {
        AnalysisResult result = new AnalysisResult(
                List.of(SERVICE), List.of(ORDER, TEST), List.of(TEST),
                CliOptions.Resolver.JAVAPARSER
        );
        String nl = System.lineSeparator();

        String expected = "\nChangeTrail - Test Impact Analysis" + nl
                + "\nChanged file:" + nl
                + "  " + SERVICE + nl
                + "\nAffected files:" + nl
                + "  " + ORDER + nl
                + "  " + TEST + nl
                + "\nAffected test files:" + nl
                + "  " + TEST + nl
                + "\nTotal affected tests: 1" + nl;

        assertEquals(expected, format(new TextFormatter(), result));
    }

    @Test
    void textHandlesMultipleChangesWithNoAffectedTests() {
        AnalysisResult result = new AnalysisResult(
                List.of(SERVICE, ORDER), List.of(), List.of(), CliOptions.Resolver.REGEX
        );

        assertEquals(List.of(
                "", "ChangeTrail - Test Impact Analysis",
                "", "Changed files:", "  " + SERVICE, "  " + ORDER,
                "", "Affected files:", "", "Affected test files:",
                "", "Total affected tests: 0"
        ), format(new TextFormatter(), result).lines().toList());
    }

    @Test
    void textPreservesNoJavaChangesMessage() {
        assertEquals("No Java files changed." + System.lineSeparator(),
                format(new TextFormatter(), emptyResult()));
    }

    @Test
    void surefirePrintsSortedFullyQualifiedNames() {
        Path otherTest = Path.of("src/test/java/com/other/OrderTest.java");
        Path defaultTest = Path.of("src/test/java/DefaultTest.java");
        AnalysisResult result = new AnalysisResult(
                List.of(SERVICE), List.of(TEST, otherTest, defaultTest),
                List.of(TEST, otherTest, defaultTest), CliOptions.Resolver.JAVAPARSER
        );

        assertEquals("-Dtest=DefaultTest,com.other.OrderTest,com.shop.OrderTest"
                        + System.lineSeparator(),
                format(new SurefireFormatter(), result));
    }

    @Test
    void surefirePrintsNothingWhenNoTestsAreAffected() {
        AnalysisResult result = new AnalysisResult(
                List.of(SERVICE), List.of(ORDER), List.of(), CliOptions.Resolver.REGEX
        );

        assertEquals("", format(new SurefireFormatter(), result));
        assertEquals("", format(new SurefireFormatter(), emptyResult()));
    }

    @Test
    void jsonReportsRelativePathsAndSelectedResolver() {
        AnalysisResult result = new AnalysisResult(
                List.of(SERVICE), List.of(ORDER, TEST), List.of(TEST),
                CliOptions.Resolver.REGEX
        );

        assertEquals(lines(
                "{",
                "  \"changedFiles\": [\"src/main/java/com/shop/Service.java\"],",
                "  \"affectedFiles\": [\"src/main/java/com/shop/Order.java\", \"src/test/java/com/shop/OrderTest.java\"],",
                "  \"affectedTests\": [\"src/test/java/com/shop/OrderTest.java\"],",
                "  \"resolver\": \"regex\"",
                "}"
        ), format(new JsonFormatter(), result));
    }

    @Test
    void jsonReportsEmptyTestsAndEmptyChangesAsArrays() {
        AnalysisResult result = new AnalysisResult(
                List.of(SERVICE), List.of(), List.of(), CliOptions.Resolver.JAVAPARSER
        );

        assertEquals(lines(
                "{",
                "  \"changedFiles\": [\"src/main/java/com/shop/Service.java\"],",
                "  \"affectedFiles\": [],",
                "  \"affectedTests\": [],",
                "  \"resolver\": \"javaparser\"",
                "}"
        ), format(new JsonFormatter(), result));

        assertEquals(lines(
                "{",
                "  \"changedFiles\": [],",
                "  \"affectedFiles\": [],",
                "  \"affectedTests\": [],",
                "  \"resolver\": \"javaparser\"",
                "}"
        ), format(new JsonFormatter(), emptyResult()));
    }

    @Test
    void jsonEscapesQuotesBackslashesAndControlCharactersInPaths() {
        // Windows forbids quotes in filenames and treats backslashes as separators.
        assumeTrue(File.separatorChar == '/');
        Path unusual = Path.of("src/main/java/A\"B\\C\t\n" + (char) 31 + ".java");
        AnalysisResult result = new AnalysisResult(
                List.of(unusual), List.of(), List.of(), CliOptions.Resolver.JAVAPARSER
        );

        assertEquals(lines(
                "{",
                "  \"changedFiles\": [\"src/main/java/A\\\"B\\\\C\\t\\n\\u001f.java\"],",
                "  \"affectedFiles\": [],",
                "  \"affectedTests\": [],",
                "  \"resolver\": \"javaparser\"",
                "}"
        ), format(new JsonFormatter(), result));
    }

    @Test
    void jsonWriterEscapesAllKindsOfControlCharactersAndUnicode() {
        String input = "\"\\\b\f\n\r\t" + (char) 0 + (char) 31 + "café";
        assertEquals("\"\\\"\\\\\\b\\f\\n\\r\\t\\u0000\\u001fcafé\"",
                JsonWriter.quote(input));
        assertEquals("[\"one\", \"two\"]", JsonWriter.array(List.of("one", "two")));
        assertEquals("[]", JsonWriter.array(List.of()));
    }

    private AnalysisResult emptyResult() {
        return new AnalysisResult(
                List.of(), List.of(), List.of(), CliOptions.Resolver.JAVAPARSER
        );
    }

    private String format(OutputFormatter formatter, AnalysisResult result) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            formatter.format(result, out);
        }

        return output.toString(StandardCharsets.UTF_8);
    }

    private String lines(String... lines) {
        return String.join(System.lineSeparator(), lines) + System.lineSeparator();
    }
}
