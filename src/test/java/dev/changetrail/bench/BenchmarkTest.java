package dev.changetrail.bench;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class BenchmarkTest {

    @TempDir
    Path directory;

    private Path project;

    @BeforeEach
    void createRepository() throws Exception {
        // The fake suite uses a POSIX shell but never invokes Maven.
        assumeTrue(Files.isExecutable(Path.of("/bin/sh")));
        try {
            assumeTrue(BenchmarkProcess.run(directory, List.of("git", "--version"),
                    Duration.ofSeconds(5)).exitCode() == 0);
        } catch (IOException e) {
            assumeTrue(false, "Git not available");
        }

        project = Files.createDirectory(directory.resolve("project"));
        git("init", "-q");
        git("config", "user.name", "Benchmark Test");
        git("config", "user.email", "benchmark@example.com");

        write(".gitignore", "target/\n");
        for (String name : List.of("A", "B", "C")) {
            write("src/main/java/example/" + name + ".java",
                    "package example;\npublic class " + name + " { public int value() { return 1; } }\n");
        }
        write("src/test/java/client/ATest.java", "package client;\nimport example.*;\nclass ATest { A a; }");
        write("src/test/java/client/OtherTest.java", "package client;\nclass OtherTest {}");
        write("src/test/java/client/BrokenTest.java", "package client;\nimport example.A;\nclass BrokenTest { A a; }");
        write("run-tests.sh", """
                set -eu
                # An old report would make the compilation failure look like a test failure.
                test ! -e target/surefire-reports || exit 99
                if grep -q changetrail-injected-fault src/main/java/example/B.java; then
                    exit 7
                fi
                mkdir -p target/surefire-reports
                if grep -q changetrail-injected-fault src/main/java/example/A.java; then
                    cat > target/surefire-reports/TEST-A.xml <<'XML'
                <testsuite name="client.ATest"><testcase classname="client.ATest"><failure/></testcase>
                <testcase classname="client.BrokenTest"><error/></testcase></testsuite>
                XML
                else
                    cat > target/surefire-reports/TEST-baseline.xml <<'XML'
                <testsuite name="client.All"><testcase classname="client.ATest"/>
                <testcase classname="client.OtherTest"/>
                <testcase classname="client.BrokenTest"><failure/></testcase></testsuite>
                XML
                fi
                exit 1
                """);
        commit();
    }

    @Test
    void benchmarksBothResolversAndRestoresEverySource() throws Exception {
        // Even the baseline must delete leftover reports.
        write("target/surefire-reports/TEST-stale.xml", "<not-a-report/>");
        Path csv = directory.resolve("results.csv");

        Run result = run(csv);

        assertEquals(0, result.exitCode(), result.errors());
        List<String> rows = Files.readAllLines(csv);
        assertEquals(4, rows.size());
        assertTrue(rows.contains("example.A,value,true,client.ATest,0,2,client.ATest,1,2,"));
        assertTrue(rows.stream().anyMatch(row -> row.startsWith("example.B,value,false,,")));
        assertTrue(rows.stream().anyMatch(row -> row.startsWith("example.C,value,true,,")));
        assertTrue(result.output().contains("Undetected by suite: 1"));
        assertTrue(result.output().contains("Build/test command failed without reports: 1"));
        assertEquals("", git("status", "--porcelain"));
        assertFalse(Files.exists(project.resolve("target/surefire-reports/TEST-stale.xml")));

        // Same seed and limit choose the same candidate on repeat runs.
        Path first = directory.resolve("first.csv");
        Path second = directory.resolve("second.csv");
        assertEquals(0, run(first, "--max-classes", "1", "--seed", "5").exitCode());
        assertEquals(0, run(second, "--max-classes", "1", "--seed", "5").exitCode());
        assertArrayEquals(Files.readAllBytes(first), Files.readAllBytes(second));
        assertEquals(2, Files.readAllLines(first).size());
    }

    @Test
    void refusesDirtyRepositoryBeforeRemovingReportsOrRunningTests() throws Exception {
        write("untracked.txt", "real work");
        write("target/surefire-reports/TEST-stale.xml", "keep");
        Path csv = directory.resolve("results.csv");

        Run result = run(csv);

        assertEquals(1, result.exitCode());
        assertTrue(result.errors().contains("Git working tree must be clean"));
        assertEquals("keep", Files.readString(project.resolve("target/surefire-reports/TEST-stale.xml")));
        assertFalse(Files.exists(csv));
    }

    @Test
    void restoresSourceWhenMutationReportCannotBeParsed() throws Exception {
        // Baseline succeeds; any injected source makes the fake provider write corrupt XML.
        write("run-tests.sh", """
                set -eu
                mkdir -p target/surefire-reports
                if grep -q changetrail-injected-fault src/main/java/example/*.java; then
                    printf '<testsuite>' > target/surefire-reports/TEST-bad.xml
                else
                    printf '<testsuite name="client.ATest"><testcase classname="client.ATest"/></testsuite>' > target/surefire-reports/TEST-baseline.xml
                fi
                """);
        commit();

        Run result = run(directory.resolve("results.csv"));

        assertEquals(1, result.exitCode());
        assertTrue(result.errors().contains("Invalid Surefire XML"));
        assertEquals("", git("status", "--porcelain"));
    }

    @Test
    void refusesBaselineWithoutReports() throws Exception {
        write("run-tests.sh", "exit 2\n");
        commit();

        Run result = run(directory.resolve("results.csv"));

        assertEquals(1, result.exitCode());
        assertTrue(result.errors().contains("Baseline produced no test classes"));
        assertEquals("", git("status", "--porcelain"));
    }

    private Run run(Path csv, String... extra) {
        List<String> args = new ArrayList<>(List.of(project.toString(),
                "--test-command", "sh run-tests.sh", "--out", csv.toString()));
        args.addAll(List.of(extra));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        int code;

        try (PrintStream out = new PrintStream(output, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errors, true, StandardCharsets.UTF_8)) {
            code = Benchmark.run(args.toArray(String[]::new), out, err);
        }

        return new Run(code, output.toString(StandardCharsets.UTF_8), errors.toString(StandardCharsets.UTF_8));
    }

    private void write(String name, String text) throws IOException {
        Path file = project.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private void commit() throws Exception {
        git("add", ".");
        git("commit", "-qm", "Fixture");
    }

    private String git(String... arguments) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        BenchmarkProcess.Result result = BenchmarkProcess.run(project, command, Duration.ofSeconds(10));
        assertEquals(0, result.exitCode(), result.stderr());
        return result.stdout();
    }

    private record Run(int exitCode, String output, String errors) {
    }
}
