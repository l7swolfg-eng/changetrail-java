package dev.changetrail;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

public class Main {

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    public static int run(String[] args, PrintStream out, PrintStream err) {

        CliOptions options;

        try {
            options = CliOptionsParser.parse(args);
        } catch (IllegalArgumentException e) {
            err.println("Error: " + e.getMessage());
            err.println(CliOptionsParser.USAGE);
            return 1;
        }

        try {
            Path projectRoot = Path.of(options.projectDirectory())
                    .toAbsolutePath()
                    .normalize();

            if (!Files.isDirectory(projectRoot)) {
                throw new IllegalArgumentException("Invalid project directory");
            }

            ChangeSet discovered = options.createChangeSource().getChangedFiles(projectRoot);
            AnalysisResult result = new ImpactAnalyzer().analyze(
                    projectRoot, discovered, options.analysisOptions(), err::println
            );

            // Surefire stdout must contain only the Maven argument.
            if (result.runAll() && options.format() == CliOptions.Format.SUREFIRE) {
                err.println("Note: Running all tests: " + String.join("; ", result.fallbackReasons()));
            }

            options.createFormatter().format(result, out);

            return 0;

        } catch (IOException | IllegalArgumentException e) {
            err.println("Error: " + e.getMessage());
            return 1;
        }
    }
}
