package dev.changetrail.bench;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SurefireReportsTest {

    @TempDir
    Path directory;

    @Test
    void readsPassingFailuresErrorsAndSkippedCasesWithoutDuplicates() throws IOException {
        write("TEST-mixed.xml", """
                <testsuite name="example.Suite" tests="5" failures="1" errors="1">
                    <testcase classname="example.Pass" name="pass"/>
                    <testcase classname="example.Fail" name="first"><failure message="bad"/></testcase>
                    <testcase classname="example.Fail" name="second"/>
                    <testcase classname="example.Error" name="error"><error>boom</error></testcase>
                    <testcase classname="example.Skip" name="skip"><skipped/></testcase>
                </testsuite>
                """);
        write("TEST-nested.xml", """
                <testsuite name="example.Outer$Nested" tests="1">
                    <testcase classname="example.Outer$Nested" name="nested"/>
                </testsuite>
                """);
        write("other.xml", "<invalid/>");
        write("TEST-not-xml.txt", "ignored");

        SurefireReports reports = SurefireReports.read(directory);

        assertEquals(Set.of("example.Pass", "example.Fail", "example.Error", "example.Skip",
                "example.Outer$Nested"), reports.testClasses());
        assertEquals(Set.of("example.Fail", "example.Error"), reports.failingClasses());
        assertEquals(2, reports.reportCount());
    }

    @Test
    void usesSuiteNameIfTestcaseClassIsMissing() throws IOException {
        write("TEST-fallback.xml", """
                <testsuite name="example.Fallback" tests="1" failures="1">
                    <testcase name="fails"><failure/></testcase>
                </testsuite>
                """);

        SurefireReports reports = SurefireReports.read(directory);
        assertEquals(Set.of("example.Fallback"), reports.testClasses());
        assertEquals(Set.of("example.Fallback"), reports.failingClasses());
    }

    @Test
    void includesSuiteSetupFailuresWithoutTestcases() throws IOException {
        write("TEST-setup.xml", """
                <testsuite name="example.Setup" tests="0" errors="1"/>
                """);

        SurefireReports reports = SurefireReports.read(directory);
        assertEquals(Set.of("example.Setup"), reports.testClasses());
        assertEquals(Set.of("example.Setup"), reports.failingClasses());
    }

    @Test
    void missingAndEmptyDirectoriesHaveNoReports() throws IOException {
        SurefireReports expected = new SurefireReports(Set.of(), Set.of(), 0);

        assertEquals(expected, SurefireReports.read(directory));
        assertEquals(expected, SurefireReports.read(directory.resolve("absent")));
    }

    @Test
    void rejectsMalformedXmlInsteadOfSilentlyTreatingItAsPassing() throws IOException {
        write("TEST-malformed.xml", "<testsuite>");

        assertThrows(IOException.class, () -> SurefireReports.read(directory));
    }

    @Test
    void rejectsExternalEntities() throws IOException {
        write("TEST-entity.xml", """
                <!DOCTYPE testsuite [
                    <!ENTITY external SYSTEM "file:///etc/passwd">
                ]>
                <testsuite name="example.Bad">
                    <testcase classname="example.Bad" name="bad">&external;</testcase>
                </testsuite>
                """);

        assertThrows(IOException.class, () -> SurefireReports.read(directory));
    }

    private void write(String name, String xml) throws IOException {
        Files.writeString(directory.resolve(name), xml);
    }
}
