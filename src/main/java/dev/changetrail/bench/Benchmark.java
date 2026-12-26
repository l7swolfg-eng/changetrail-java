package dev.changetrail.bench;

import com.github.javaparser.ParseProblemException;
import dev.changetrail.analysis.AnalysisOptions;
import dev.changetrail.analysis.AnalysisResult;
import dev.changetrail.analysis.ImpactAnalyzer;
import dev.changetrail.change.ChangeSet;
import dev.changetrail.graph.JavaFileScanner;
import dev.changetrail.resolve.ResolverType;

import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/**
 * Compares the tests selected by each resolver with the tests that fail after a fault is
 * injected.
 */
public class Benchmark {

    private static final Path MAIN_ROOT = Path.of("src/main/java");
    private static final Path TEST_ROOT = Path.of("src/test/java");
    private static final Path REPORTS = Path.of("target/surefire-reports");
    private static final Duration GIT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration TEST_TIMEOUT = Duration.ofMinutes(10);

    /**
     * Creates the command-line entry point. Use {@link #run} to benchmark without exiting the
     * JVM.
     */
    public Benchmark() {
    }

    /**
     * Runs the fault-injection benchmark and exits with its status.
     *
     * @param args the project directory followed by optional benchmark settings
     */
    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /**
     * Runs the baseline and fault trials, writes a CSV, and prints a summary without exiting
     * the JVM.
     *
     * @param args the project directory and benchmark options
     * @param out the stream for progress and summary output
     * @param err the stream for diagnostics and usage help
     * @return 0 on completion, or 1 for invalid input, interruption, or a failed benchmark
     */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        BenchmarkOptions options;
        try {
            options = BenchmarkOptions.parse(args);
        } catch (IllegalArgumentException e) {
            err.println("Error: " + e.getMessage());
            err.println(BenchmarkOptions.USAGE);
            return 1;
        }

        try {
            execute(options, out, err);
            return 0;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            err.println("Error: Benchmark interrupted");
            return 1;
        } catch (IOException | IllegalArgumentException | ParseProblemException e) {
            err.println("Error: " + e.getMessage());
            return 1;
        }
    }

    private static void execute(BenchmarkOptions options, PrintStream out, PrintStream err)
            throws IOException, InterruptedException {
        Path root = options.projectRoot().toRealPath();
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("Invalid project directory: " + root);
        }

        requireCleanTree(root);
        List<Path> candidates = new ArrayList<>(JavaFileScanner.findJavaFiles(root.resolve(MAIN_ROOT)));
        validateMutationPaths(root, candidates);
        Collections.shuffle(candidates, new Random(options.seed()));
        candidates = candidates.subList(0, Math.min(candidates.size(), options.maxClasses()));

        out.println("Running baseline suite...");
        TestRun baseline = runTests(root, options.testCommand());

        if (baseline.reports().reportCount() == 0 || baseline.reports().testClasses().isEmpty()) {
            throw new IOException("Baseline produced no test classes in Surefire reports (exit "
                    + baseline.exitCode() + ").\n" + baseline.diagnostics());
        }

        Set<String> baselineFailures = baseline.reports().failingClasses();
        out.println("Baseline test classes: " + baseline.reports().testClasses().size());
        out.println("Excluded baseline failures: " + String.join(", ", new TreeSet<>(baselineFailures)));
        out.println("Seed: " + options.seed());

        List<BenchmarkResult> results = new ArrayList<>();
        int skipped = 0;
        ImpactAnalyzer analyzer = new ImpactAnalyzer();

        for (Path file : candidates) {
            // Refuse to overwrite changes made by a test command or an external editor.
            requireCleanSources(root, file);
            var mutation = FaultInjector.inject(file);

            if (mutation.isEmpty()) {
                skipped++;
                out.println("Skipping (no concrete method): " + root.relativize(file));
                continue;
            }

            // AutoCloseable restores the original bytes in a finally block, even on failure.
            try (FaultInjector.InjectedFault fault = mutation.get()) {
                out.println("Testing fault: " + fault.description());
                TestRun run = runTests(root, options.testCommand());
                boolean compiled = run.exitCode() == 0 || run.reports().reportCount() > 0;
                if (!compiled) {
                    err.println("Note: Test command failed without reports for " + fault.description()
                            + " (exit " + run.exitCode() + ").\n" + run.diagnostics());
                } else if (run.reports().reportCount() == 0) {
                    err.println("Note: No Surefire reports for " + fault.description());
                }

                // Keep baseline classes even if a failed build or fail-fast run reports fewer tests.
                Set<String> total = new HashSet<>(baseline.reports().testClasses());
                total.addAll(run.reports().testClasses());
                total.removeAll(baselineFailures);

                Set<String> failing = new HashSet<>(run.reports().failingClasses());
                failing.removeAll(baselineFailures);

                Map<ResolverType, BenchmarkResult.Selection> selections =
                        new EnumMap<>(ResolverType.class);
                ChangeSet changes = new ChangeSet(List.of(file), List.of(), List.of());

                for (ResolverType resolver : ResolverType.values()) {
                    AnalysisResult impact = analyzer.analyze(root, changes,
                            new AnalysisOptions(resolver, List.of(), false));
                    selections.put(resolver, measureSelection(impact, total, failing));
                }

                int separator = fault.description().lastIndexOf('.');
                results.add(new BenchmarkResult(fault.description().substring(0, separator),
                        fault.description().substring(separator + 1), compiled, failing, selections));
            }
        }

        BenchmarkOutput.writeCsv(options.output(), results);
        out.println("Production files skipped (no concrete method): " + skipped);
        BenchmarkOutput.printSummary(results, out);
        out.println("CSV written to " + options.output());
    }

    static BenchmarkResult.Selection measureSelection(
            AnalysisResult impact, Set<String> total, Set<String> failing
    ) {
        Set<String> selectedSources = new HashSet<>();
        for (Path file : impact.affectedTests()) {
            if (file.startsWith(TEST_ROOT)) {
                String name = TEST_ROOT.relativize(file).toString();
                selectedSources.add(name.substring(0, name.length() - ".java".length())
                        .replace(File.separatorChar, '.'));
            }
        }

        Set<String> selected = new HashSet<>();
        for (String testClass : total) {
            // A selected outer test source also selects its nested JUnit test classes.
            if (impact.runAll() || selectedSources.stream().anyMatch(source ->
                    testClass.equals(source) || testClass.startsWith(source + "$"))) {
                selected.add(testClass);
            }
        }

        Set<String> missed = new HashSet<>(failing);
        missed.removeAll(selected);
        return new BenchmarkResult.Selection(selected.size(), total.size(), missed);
    }

    private static void requireCleanTree(Path root) throws IOException, InterruptedException {
        String status = git(root, "status", "--porcelain", "--untracked-files=all");
        if (!status.isEmpty()) {
            throw new IllegalArgumentException("Git working tree must be clean before benchmarking.\n" + status);
        }
    }

    private static void validateMutationPaths(Path root, List<Path> candidates)
            throws IOException, InterruptedException {
        String trackedReports = git(root, "ls-files", "-z", "--", gitPath(REPORTS));
        if (!trackedReports.isEmpty()) {
            throw new IllegalArgumentException("Cannot delete tracked Surefire reports: " + REPORTS);
        }

        Set<String> tracked = new HashSet<>(Arrays.asList(
                git(root, "ls-files", "-z", "--", gitPath(MAIN_ROOT)).split("\u0000")));

        for (Path file : candidates) {
            if (!tracked.contains(gitPath(root.relativize(file)))
                    || Files.isSymbolicLink(file) || !file.toRealPath().startsWith(root)) {
                throw new IllegalArgumentException("Refusing to mutate untracked or linked source: " + file);
            }
        }
    }

    private static void requireCleanSources(Path root, Path file) throws IOException, InterruptedException {
        String status = git(root, "status", "--porcelain", "--", gitPath(root.relativize(file)));
        if (!status.isEmpty() || Files.isSymbolicLink(file) || !file.toRealPath().startsWith(root)) {
            throw new IllegalArgumentException("Production source changed during benchmark: " + file);
        }
    }

    private static String gitPath(Path path) {
        return path.toString().replace(File.separatorChar, '/');
    }

    private static String git(Path root, String... arguments) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        BenchmarkProcess.Result result = BenchmarkProcess.run(root, command, GIT_TIMEOUT);
        if (result.exitCode() != 0) {
            throw new IOException("Git command failed (exit " + result.exitCode() + "): " + result.stderr());
        }
        return result.stdout();
    }

    private static TestRun runTests(Path root, String command) throws IOException, InterruptedException {
        Path reports = root.resolve(REPORTS);
        deleteReports(root, reports);
        boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows");
        List<String> shell = windows ? List.of("cmd.exe", "/d", "/s", "/c", command)
                : List.of("sh", "-c", command);
        BenchmarkProcess.Result process = BenchmarkProcess.run(root, shell, TEST_TIMEOUT);
        return new TestRun(process.exitCode(), SurefireReports.read(reports),
                process.stdout() + process.stderr());
    }

    private static void deleteReports(Path root, Path reports) throws IOException {
        // Never follow a linked build directory when deleting old reports.
        if (Files.isSymbolicLink(root.resolve("target")) || Files.isSymbolicLink(reports)) {
            throw new IOException("Refusing to delete linked Surefire reports: " + reports);
        }

        if (Files.exists(reports)) {
            try (var paths = Files.walk(reports)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
    }

    private record TestRun(int exitCode, SurefireReports reports, String diagnostics) {
    }
}
