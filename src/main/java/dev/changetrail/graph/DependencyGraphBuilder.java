package dev.changetrail.graph;

import dev.changetrail.resolve.RegexResolver;
import dev.changetrail.resolve.JavaPackageScanner;
import dev.changetrail.resolve.ProjectIndex;
import dev.changetrail.resolve.DependencyResolver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Indexes Java sources before connecting files to their dependencies in a single graph.
 */
public class DependencyGraphBuilder {

    /**
     * Creates a builder with no stored project state. Each build starts with a new index.
     */
    public DependencyGraphBuilder() {
    }

    /**
     * Connects the Java files under a single source directory using the regex resolver.
     *
     * @param sourceRoot the directory to scan recursively
     * @return a graph that includes files even when no other file depends on them
     * @throws IllegalArgumentException if the required source directory is missing or invalid
     * @throws IOException if a directory or source file cannot be read
     */
    public static DependencyGraph build(Path sourceRoot) throws IOException {
        return build(sourceRoot, new RegexResolver());
    }

    /**
     * Connects the Java files under a single source directory.
     *
     * @param sourceRoot the directory to scan recursively
     * @param resolver the strategy for finding direct dependencies
     * @return a graph that includes files even when no other file depends on them
     * @throws IllegalArgumentException if the required source directory is missing or invalid
     * @throws IOException if a directory or source file cannot be read
     */
    public static DependencyGraph build(
            Path sourceRoot,
            DependencyResolver resolver
    ) throws IOException {
        List<Path> files = JavaFileScanner.findJavaFiles(sourceRoot);
        return buildFromFiles(files, resolver);
    }

    /**
     * Connects production files and any test files in the same graph using the regex resolver.
     *
     * @param projectRoot the Maven project directory containing {@code src/main/java}
     * @return a graph that includes files even when no other file depends on them
     * @throws IllegalArgumentException if the required source directory is missing or invalid
     * @throws IOException if a directory or source file cannot be read
     */
    public static DependencyGraph buildProject(Path projectRoot) throws IOException {
        return buildProject(projectRoot, new RegexResolver());
    }

    /**
     * Connects production files and any test files in the same graph.
     *
     * @param projectRoot the Maven project directory containing {@code src/main/java}
     * @param resolver the strategy for finding direct dependencies
     * @return a graph that includes files even when no other file depends on them
     * @throws IllegalArgumentException if the required source directory is missing or invalid
     * @throws IOException if a directory or source file cannot be read
     */
    public static DependencyGraph buildProject(
            Path projectRoot,
            DependencyResolver resolver
    ) throws IOException {
        Path mainRoot = projectRoot.resolve("src/main/java");
        Path testRoot = projectRoot.resolve("src/test/java");

        List<Path> files = new ArrayList<>(
                JavaFileScanner.findJavaFiles(mainRoot)
        );

        if (Files.isDirectory(testRoot)) {
            files.addAll(JavaFileScanner.findJavaFiles(testRoot));
        }

        return buildFromFiles(files, resolver);
    }

    private static DependencyGraph buildFromFiles(
            List<Path> files,
            DependencyResolver resolver
    ) throws IOException {

        DependencyGraph graph = new DependencyGraph();
        Map<String, Path> classFiles = new HashMap<>();
        // Groups source files by their declared package.
        Map<String, Map<String, Path>> packageFiles = new HashMap<>();

        // First pass: identify each class by its package and filename.
        for (Path file : files) {
            graph.addFile(file);

            String fileName = file.getFileName().toString();
            String simpleName = fileName.substring(0, fileName.length() - 5);

            String packageName = JavaPackageScanner.findPackage(file)
                    .orElse("");

            String className = packageName.isEmpty()
                    ? simpleName
                    : packageName + "." + simpleName;

            classFiles.put(className, file);
            packageFiles
                    .computeIfAbsent(packageName, key -> new HashMap<>())
                    .put(simpleName, file);
        }

        ProjectIndex index = new ProjectIndex(classFiles, packageFiles);

        // Second pass: use the resolver to connect dependent files.
        for (Path file : files) {
            for (Path dependency : resolver.resolveDependencies(
                    file, index
            )) {
                graph.addDependency(file, dependency);
            }
        }

        return graph;
    }
}
