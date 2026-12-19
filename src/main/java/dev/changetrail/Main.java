package dev.changetrail;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public class Main {

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    public static int run(String[] args, PrintStream out, PrintStream err) {

        if (args.length < 2) {
            return printUsage(err);
        }

        boolean sinceMode = args[1].equals("--since");

        if (sinceMode) {
            if (args.length != 3 || args[2].isBlank() || args[2].startsWith("-")) {
                return printUsage(err);
            }
        } else if (Arrays.asList(args).subList(1, args.length).contains("--since")) {
            return printUsage(err);
        }

        try {
            Path projectRoot = Path.of(args[0])
                    .toAbsolutePath()
                    .normalize();

            if (!Files.isDirectory(projectRoot)) {
                throw new IllegalArgumentException("Invalid project directory");
            }

            ChangeSource changeSource = sinceMode
                    ? new GitDiffSource(args[2], err)
                    : new ExplicitFileSource(
                            Arrays.asList(args).subList(1, args.length)
                    );

            List<Path> changedFiles = changeSource.getChangedFiles(projectRoot);

            if (changedFiles.isEmpty()) {
                out.println("No Java files changed.");
                return 0;
            }

            for (Path file : changedFiles) {
                validateChangedFile(projectRoot, file);
            }

            // Build the graph once for all changed files.
            DependencyGraph graph =
                    DependencyGraphBuilder.buildProject(projectRoot);

            Set<Path> affected = new TreeSet<>();

            for (Path file : changedFiles) {
                affected.addAll(graph.getAffectedFiles(file));
            }

            // Changed files are listed separately from their dependents.
            affected.removeAll(changedFiles);

            out.println("\nChangeTrail - Test Impact Analysis");

            out.println(changedFiles.size() == 1
                    ? "\nChanged file:" : "\nChanged files:");

            for (Path file : changedFiles) {
                out.println("  " + projectRoot.relativize(file));
            }

            out.println("\nAffected files:");
            for (Path file : affected) {
                out.println("  " + projectRoot.relativize(file));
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

            out.println("\nAffected test files:");
            for (Path file : affectedTests) {
                out.println("  " + projectRoot.relativize(file));
            }

            out.println("\nTotal affected tests: "
                    + affectedTests.size());

            return 0;

        } catch (IOException | IllegalArgumentException e) {
            err.println("Error: " + e.getMessage());
            return 1;
        }
    }

    private static int printUsage(PrintStream err) {
        err.println(
                "Usage: ChangeTrail <project-directory> <changed-file> [<changed-file>...]"
        );
        err.println("       ChangeTrail <project-directory> --since <ref>");
        return 1;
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
