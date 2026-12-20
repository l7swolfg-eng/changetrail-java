package dev.changetrail;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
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

            ChangeSource changeSource = options.createChangeSource(err);

            List<Path> changedFiles = changeSource.getChangedFiles(projectRoot);

            Set<Path> affected = new TreeSet<>();

            // Skip graph construction when Git found no Java changes.
            if (!changedFiles.isEmpty()) {
                for (Path file : changedFiles) {
                    validateChangedFile(projectRoot, file);
                }

                // Build the graph once for all changed files.
                DependencyGraph graph =
                        DependencyGraphBuilder.buildProject(projectRoot, options.createResolver());

                for (Path file : changedFiles) {
                    affected.addAll(graph.getAffectedFiles(file));
                }

                // Changed files are listed separately from their dependents.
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

            AnalysisResult result = new AnalysisResult(
                    relativePaths(projectRoot, changedFiles),
                    relativePaths(projectRoot, affected),
                    relativePaths(projectRoot, affectedTests),
                    options.resolver()
            );

            options.createFormatter().format(result, out);

            return 0;

        } catch (IOException | IllegalArgumentException e) {
            err.println("Error: " + e.getMessage());
            return 1;
        }
    }

    private static List<Path> relativePaths(Path projectRoot, Collection<Path> files) {
        return files.stream()
                .map(projectRoot::relativize)
                .toList();
    }

    private static void validateChangedFile(Path projectRoot, Path changedFile) {
        Path displayPath = projectRoot.getRoot().equals(changedFile.getRoot())
                ? projectRoot.relativize(changedFile) : changedFile;

        if (!Files.isRegularFile(changedFile)
                || !changedFile.toString().endsWith(".java")) {
            throw new IllegalArgumentException("Invalid Java file: " + displayPath);
        }

        Path mainRoot = projectRoot.resolve("src/main/java");
        Path testRoot = projectRoot.resolve("src/test/java");

        if (!changedFile.startsWith(mainRoot)
                && !changedFile.startsWith(testRoot)) {
            throw new IllegalArgumentException(
                    "Changed file must be inside a Maven Java source directory: "
                            + displayPath
            );
        }
    }
}
