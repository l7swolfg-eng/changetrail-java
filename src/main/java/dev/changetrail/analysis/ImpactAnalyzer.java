package dev.changetrail.analysis;

import dev.changetrail.change.ChangeSet;
import dev.changetrail.change.ChangeSource;
import dev.changetrail.change.IgnoreRules;
import dev.changetrail.graph.DependencyGraph;
import dev.changetrail.graph.DependencyGraphBuilder;
import dev.changetrail.graph.JavaFileScanner;
import dev.changetrail.resolve.ResolverType;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/**
 * Selects tests that depend on changed Java files. It can also select the full suite for
 * changes the dependency graph cannot represent.
 */
public class ImpactAnalyzer {

    /**
     * Creates an analyzer that can be reused across projects without retaining a previous
     * graph.
     */
    public ImpactAnalyzer() {
    }

    /**
     * Selects tests without emitting diagnostic notes.
     *
     * @param projectRoot the directory containing the project
     * @param changes changes with normalized absolute paths, before filtering
     * @param options the resolver, ignore rules, and fallback policy
     * @return the test selection, affected files, ignored paths, and any fallback reasons
     * @throws IllegalArgumentException if the project root or an ignore pattern is invalid
     * @throws IOException if a directory or source file cannot be read
     */
    public AnalysisResult analyze(
            Path projectRoot, ChangeSet changes, AnalysisOptions options
    ) throws IOException {
        return analyze(projectRoot, changes, options, note -> {});
    }

    /**
     * Selects tests and reports ignored changes as they are encountered.
     *
     * @param projectRoot the directory containing the project
     * @param discovered changes with normalized absolute paths, before filtering
     * @param options the resolver, ignore rules, and fallback policy
     * @param notes receives notices about ignored paths and skipped changes
     * @return the test selection, affected files, ignored paths, and any fallback reasons
     * @throws IllegalArgumentException if the project root or an ignore pattern is invalid
     * @throws IOException if a directory or source file cannot be read
     */
    public AnalysisResult analyze(
            Path projectRoot, ChangeSet discovered, AnalysisOptions options, Consumer<String> notes
    ) throws IOException {
        return analyze(projectRoot, root -> discovered, options, notes);
    }

    /**
     * Validates the project before asking the source for changes, then selects affected tests.
     *
     * @param projectRoot the directory containing the project
     * @param source the source to query with the normalized absolute project path
     * @param options the resolver, ignore rules, and fallback policy
     * @param notes receives notices about ignored paths and skipped changes
     * @return the test selection, affected files, ignored paths, and any fallback reasons
     * @throws IllegalArgumentException if the project root or an ignore pattern is invalid or a
     *     supplied file is missing
     * @throws IOException if changes or source files cannot be read
     */
    public AnalysisResult analyze(
            Path projectRoot, ChangeSource source, AnalysisOptions options, Consumer<String> notes
    ) throws IOException {
        projectRoot = projectRoot.toAbsolutePath().normalize();

        if (!Files.isDirectory(projectRoot)) {
            throw new IllegalArgumentException("Invalid project directory");
        }

        // Validate the root before looking up files or starting Git.
        ChangeSet discovered = source.getChangedFiles(projectRoot);
        IgnoreRules.FilteredChanges filtered =
                new IgnoreRules(options.ignoreGlobs()).filter(projectRoot, discovered);
        ChangeSet changes = filtered.changes();
        List<Path> ignoredFiles = new ArrayList<>(filtered.ignoredFiles());

        // Emit notes immediately so they are preserved even if analysis fails later.
        for (Path file : ignoredFiles) {
            notes.accept("Note: Ignoring file: " + displayPath(projectRoot, file));
        }

        List<String> reasons = fallbackReasons(projectRoot, changes);

        if (!reasons.isEmpty() && !options.noFallback()) {
            return selectAllTests(projectRoot, changes, options.resolver(), reasons, ignoredFiles);
        }

        for (String reason : reasons) {
            notes.accept("Note: Ignoring change (--no-fallback): " + reason);
        }

        ignoredFiles.addAll(changes.otherFiles());
        ignoredFiles.addAll(changes.deletedFiles());

        return analyzeJavaChanges(projectRoot, changes.javaFiles(), options, ignoredFiles);
    }

    private static AnalysisResult analyzeJavaChanges(
            Path projectRoot, List<Path> changedFiles, AnalysisOptions options, List<Path> ignoredFiles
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
            Path projectRoot, ChangeSet changes, ResolverType resolver,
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
