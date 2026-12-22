package dev.changetrail.bench;

import dev.changetrail.AnalysisResult;
import dev.changetrail.CliOptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BenchmarkSummaryTest {

    @Test
    void calculatesUnweightedSelectionAverageAndFaultLevelSafety() {
        List<BenchmarkResult> results = List.of(
                result(true, Set.of("A", "B"), selection(2, 4), selection(3, 4)),
                result(true, Set.of("C", "D"), selection(1, 5, "C", "D"), selection(2, 5)),
                result(true, Set.of(), selection(0, 4), selection(1, 4)),
                result(false, Set.of(), selection(4, 4), selection(4, 4))
        );

        BenchmarkSummary regex = BenchmarkSummary.summarize(results, CliOptions.Resolver.REGEX);
        assertEquals(4, regex.classesTried());
        assertEquals(2, regex.detectedFaults());
        assertEquals(1, regex.undetectedFaults());
        assertEquals(1, regex.uncompiledFaults());
        assertEquals((50.0 + 20.0) / 3, regex.averageSelectedPercent().orElseThrow(), 0.0001);
        assertEquals(50.0, regex.safetyRate().orElseThrow(), 0.0001);
        assertEquals(2, regex.totalMissedTests());

        BenchmarkSummary javaParser = BenchmarkSummary.summarize(results, CliOptions.Resolver.JAVAPARSER);
        assertEquals((75.0 + 40.0 + 25.0) / 3, javaParser.averageSelectedPercent().orElseThrow(), 0.0001);
        assertEquals(100.0, javaParser.safetyRate().orElseThrow(), 0.0001);
        assertEquals(0, javaParser.totalMissedTests());
    }

    @Test
    void undefinedRatesAreNotReportedAsPerfectSafety() {
        BenchmarkSummary summary = BenchmarkSummary.summarize(List.of(
                result(true, Set.of(), selection(0, 0), selection(0, 0)),
                result(false, Set.of(), selection(0, 8), selection(0, 8))
        ), CliOptions.Resolver.REGEX);

        assertEquals(0, summary.detectedFaults());
        assertTrue(summary.averageSelectedPercent().isEmpty());
        assertTrue(summary.safetyRate().isEmpty());
        assertEquals(0, summary.totalMissedTests());
    }

    @Test
    void emptyBenchmarkHasNoRates() {
        BenchmarkSummary summary = BenchmarkSummary.summarize(List.of(), CliOptions.Resolver.JAVAPARSER);

        assertEquals(0, summary.classesTried());
        assertTrue(summary.averageSelectedPercent().isEmpty());
        assertTrue(summary.safetyRate().isEmpty());
    }

    @Test
    void measuresActualTestClassesAndIncludesNestedTestsOfSelectedSources() {
        AnalysisResult impact = new AnalysisResult(List.of(), List.of(),
                List.of(Path.of("src/test/java/example/OuterTest.java"),
                        Path.of("src/test/java/example/Helper.java")),
                CliOptions.Resolver.JAVAPARSER, false, List.of(), List.of());

        BenchmarkResult.Selection actual = Benchmark.measureSelection(impact,
                Set.of("example.OuterTest", "example.OuterTest$Nested", "example.OtherTest"),
                Set.of("example.OuterTest$Nested", "example.OtherTest"));

        assertEquals(selection(2, 3, "example.OtherTest"), actual);
    }

    private static BenchmarkResult result(boolean compiled, Set<String> failing,
                                          BenchmarkResult.Selection regex,
                                          BenchmarkResult.Selection javaParser) {
        return new BenchmarkResult("example.Production", "method", compiled, failing,
                Map.of(CliOptions.Resolver.REGEX, regex, CliOptions.Resolver.JAVAPARSER, javaParser));
    }

    private static BenchmarkResult.Selection selection(int selected, int total, String... missed) {
        return new BenchmarkResult.Selection(selected, total, Set.of(missed));
    }
}
