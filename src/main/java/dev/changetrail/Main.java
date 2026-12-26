package dev.changetrail;

import dev.changetrail.analysis.AnalysisOptions;
import dev.changetrail.analysis.AnalysisResult;
import dev.changetrail.analysis.ImpactAnalyzer;
import dev.changetrail.change.ChangeSource;
import dev.changetrail.change.ExplicitFileSource;
import dev.changetrail.change.GitDiffSource;
import dev.changetrail.cli.CliOptions;
import dev.changetrail.cli.CliOptionsParser;
import dev.changetrail.output.JsonFormatter;
import dev.changetrail.output.OutputFormatter;
import dev.changetrail.output.SurefireFormatter;
import dev.changetrail.output.TextFormatter;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;

/**
 * Selects tests from the command line and prints the selection without running the tests.
 */
public class Main {

    /**
     * Creates the command-line entry point. Use {@link #run} to select tests without exiting
     * the JVM.
     */
    public Main() {
    }

    /**
     * Prints the test selection and exits with the status from {@link #run}.
     *
     * @param args the project directory followed by changed files or Git options and analysis
     *     flags
     */
    public static void main(String[] args) {
        // Exit here so tests can call run() without stopping Java.
        System.exit(run(args, System.out, System.err));
    }

    /**
     * Selects tests without executing them or terminating the JVM.
     *
     * @param args the project directory, change source, and optional flags
     * @param out the stream for the test selection
     * @param err the stream for diagnostics and usage help
     * @return 0 on success, including an empty selection; 1 on invalid input or analysis
     *     failure
     */
    public static int run(String[] args, PrintStream out, PrintStream err) {

        // Keep the information from the command in one object.
        CliOptions options;

        try {
            // Read the arguments so we can look up each value by name.
            options = CliOptionsParser.parse(args);
        } catch (IllegalArgumentException e) {
            err.println("Error: " + e.getMessage());
            // Show the correct way to write the command when the args are invalid.
            err.println(CliOptionsParser.USAGE);
            return 1;
        }

        try {
            Path projectRoot = Path.of(options.projectDirectory());
            ChangeSource source = createChangeSource(options);
            AnalysisResult result = new ImpactAnalyzer().analyze(
                    projectRoot, source, analysisOptions(options), err::println
            );

            // Keep notes separate so scripts can pass the test list directly to Maven.
            if (result.runAll() && options.format() == CliOptions.Format.SUREFIRE) {
                err.println("Note: Running all tests: " + String.join("; ", result.fallbackReasons()));
            }

            // Print the selection as text, JSON, or a Maven argument.
            createFormatter(options).format(result, out);

            return 0;

        } catch (IOException | IllegalArgumentException e) {
            // The command was understood. Show only the specific problem.
            err.println("Error: " + e.getMessage());
            return 1;
        }
    }

    private static ChangeSource createChangeSource(CliOptions options) {
        if (options.sinceRef().isPresent()) {
            return new GitDiffSource(options.sinceRef().get());
        }

        return new ExplicitFileSource(options.changedFiles());
    }

    private static OutputFormatter createFormatter(CliOptions options) {
        return switch (options.format()) {
            case TEXT -> new TextFormatter();
            case SUREFIRE -> new SurefireFormatter();
            case JSON -> new JsonFormatter();
        };
    }

    private static AnalysisOptions analysisOptions(CliOptions options) {
        return new AnalysisOptions(options.resolver(), options.ignoreGlobs(), options.noFallback());
    }
}
