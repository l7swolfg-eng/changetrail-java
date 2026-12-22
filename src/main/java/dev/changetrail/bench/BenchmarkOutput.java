package dev.changetrail.bench;

import dev.changetrail.CliOptions;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.Set;

final class BenchmarkOutput {

    private BenchmarkOutput() {
    }

    static void writeCsv(Path output, List<BenchmarkResult> results) throws IOException {
        try (var writer = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
            List<String> header = new ArrayList<>(List.of("class", "method", "compiled", "failingTests"));
            for (CliOptions.Resolver resolver : CliOptions.Resolver.values()) {
                String name = resolver.name().toLowerCase(Locale.ROOT);
                header.addAll(List.of(name + "SelectedCount", name + "TotalTests", name + "MissedTests"));
            }
            writer.write(csvRow(header));
            writer.newLine();

            for (BenchmarkResult result : results) {
                List<String> row = new ArrayList<>(List.of(result.className(), result.method(),
                        Boolean.toString(result.compiled()), joined(result.failingTests())));

                for (CliOptions.Resolver resolver : CliOptions.Resolver.values()) {
                    BenchmarkResult.Selection selection = result.selections().get(resolver);
                    row.addAll(List.of(Integer.toString(selection.selectedCount()),
                            Integer.toString(selection.totalTests()), joined(selection.missedTests())));
                }

                writer.write(csvRow(row));
                writer.newLine();
            }
        }
    }

    private static String joined(Set<String> classes) {
        return String.join(";", classes.stream().sorted().toList());
    }

    private static String csvRow(List<String> fields) {
        return String.join(",", fields.stream().map(BenchmarkOutput::escape).toList());
    }

    private static String escape(String value) {
        if (value.contains(",") || value.contains("\"") || value.contains("\r") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    static void printSummary(List<BenchmarkResult> results, PrintStream out) {
        out.println();
        out.println("Benchmark summary");
        out.printf("%-12s %13s %16s %16s %13s %13s%n",
                "Resolver", "Classes tried", "Faults detected", "Avg selected %", "Safety rate %", "Missed tests");

        for (CliOptions.Resolver resolver : CliOptions.Resolver.values()) {
            BenchmarkSummary summary = BenchmarkSummary.summarize(results, resolver);
            out.printf(Locale.ROOT, "%-12s %13d %16d %16s %13s %13d%n",
                    resolver.name().toLowerCase(Locale.ROOT), summary.classesTried(), summary.detectedFaults(),
                    percent(summary.averageSelectedPercent()), percent(summary.safetyRate()), summary.totalMissedTests());
        }

        BenchmarkSummary summary = BenchmarkSummary.summarize(results, CliOptions.Resolver.REGEX);
        out.println("Undetected by suite: " + summary.undetectedFaults());
        out.println("Build/test command failed without reports: " + summary.uncompiledFaults());
    }

    private static String percent(OptionalDouble value) {
        return value.isPresent() ? String.format(Locale.ROOT, "%.2f", value.getAsDouble()) : "N/A";
    }
}
