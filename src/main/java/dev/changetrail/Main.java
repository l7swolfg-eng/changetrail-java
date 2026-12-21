package dev.changetrail;

import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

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
            IgnoreRules.FilteredChanges filtered =
                    new IgnoreRules(options.ignoreGlobs()).filter(projectRoot, discovered);
            ChangeSet changes = filtered.changes();
            List<Path> ignoredFiles = new ArrayList<>(filtered.ignoredFiles());

            for (Path file : ignoredFiles) {
                err.println("Note: Ignoring file: " + displayPath(projectRoot, file));
            }

            List<String> reasons = fallbackReasons(projectRoot, changes);

            AnalysisResult result;

            if (!reasons.isEmpty() && !options.noFallback()) {
                result = selectAllTests(projectRoot, changes, options.resolver(), reasons, ignoredFiles);

                // Surefire stdout must contain only the Maven argument.
                if (options.format() == CliOptions.Format.SUREFIRE) {
                    err.println("Note: Running all tests: " + String.join("; ", reasons));
                }
            } else {
                for (String reason : reasons) {
                    err.println("Note: Ignoring change (--no-fallback): " + reason);
                }

                ignoredFiles.addAll(changes.otherFiles());
                ignoredFiles.addAll(changes.deletedFiles());
                result = analyze(projectRoot, changes.javaFiles(), options, ignoredFiles);
            }

            options.createFormatter().format(result, out);

            return 0;

        } catch (IOException | IllegalArgumentException e) {
            err.println("Error: " + e.getMessage());
            return 1;
        }
    }

    private static AnalysisResult analyze(
            Path projectRoot, List<Path> changedFiles, CliOptions options, List<Path> ignoredFiles
    ) throws IOException {
        Set<Path> affected = new TreeSet<>();

        if (!changedFiles.isEmpty()) {
            // Build the graph once for all analyzable Java changes.
            DependencyGraph graph =
                    DependencyGraphBuilder.buildProject(projectRoot, options.createResolver());

            for (Path file : changedFiles) {
                affected.addAll(graph.getAffectedFiles(file));
            }

            affected.removeAll(changedFiles);
        }

        // Include affected tests and tests that were changed directly.
        Set<Path> affectedTests = new TreeSet<>();

        for (Path file : affected) {
            if (TestFileIdentifier.isTestFile(file)) {
                affectedTests.add(file);
            }
        }

        for (Path file : changedFiles) {
            if (TestFileIdentifier.isTestFile(file)) {
                affectedTests.add(file);
            }
        }

        return new AnalysisResult(
                relativePaths(projectRoot, changedFiles),
                relativePaths(projectRoot, affected),
                relativePaths(projectRoot, affectedTests),
                options.resolver(),
                false,
                List.of(),
                relativePaths(projectRoot, ignoredFiles)
        );
    }

    private static List<String> fallbackReasons(Path projectRoot, ChangeSet changes) {
        List<String> reasons = new ArrayList<>();

        for (Path file : changes.otherFiles()) {
            reasons.add(displayPath(projectRoot, file) + " changed");
        }

        for (Path file : changes.deletedFiles()) {
            reasons.add("deleted: " + displayPath(projectRoot, file));
        }

        return List.copyOf(reasons);
    }

    private static AnalysisResult selectAllTests(
            Path projectRoot, ChangeSet changes, CliOptions.Resolver resolver,
            List<String> reasons, List<Path> ignoredFiles
    ) throws IOException {
        List<Path> changedFiles = new ArrayList<>(changes.javaFiles());
        changedFiles.addAll(changes.otherFiles());
        changedFiles.addAll(changes.deletedFiles());

        // The graph cannot reliably account for these changes, so scan tests directly.
        Path testRoot = projectRoot.resolve("src/test/java");
        List<Path> tests = Files.isDirectory(testRoot)
                ? JavaFileScanner.findJavaFiles(testRoot) : List.of();

        Set<Path> affected = new TreeSet<>(tests);
        affected.removeAll(changedFiles);

        return new AnalysisResult(
                relativePaths(projectRoot, changedFiles),
                relativePaths(projectRoot, affected),
                relativePaths(projectRoot, tests),
                resolver,
                true,
                reasons,
                relativePaths(projectRoot, ignoredFiles)
        );
    }

    private static List<Path> relativePaths(Path projectRoot, Collection<Path> files) {
        return files.stream()
                .map(file -> relativePath(projectRoot, file))
                .toList();
    }

    private static Path relativePath(Path projectRoot, Path file) {
        return projectRoot.getRoot().equals(file.getRoot())
                ? projectRoot.relativize(file) : file;
    }

    private static String displayPath(Path projectRoot, Path file) {
        return relativePath(projectRoot, file).toString().replace(File.separatorChar, '/');
    }
}
