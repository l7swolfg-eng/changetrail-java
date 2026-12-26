package dev.changetrail.resolve;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Maps class names to source files in an immutable snapshot of the project.
 *
 * @param classFiles source paths keyed by fully qualified class name
 * @param packageFiles simple class names and paths grouped by package
 */
public record ProjectIndex(
        Map<String, Path> classFiles,
        Map<String, Map<String, Path>> packageFiles
) {

    /**
     * Copies both lookups, including the class map inside each package.
     *
     * @param classFiles source paths keyed by fully qualified class name
     * @param packageFiles simple class names and paths grouped by package
     * @throws NullPointerException if a map, key, or value is null
     */
    public ProjectIndex {
        classFiles = Map.copyOf(classFiles);

        Map<String, Map<String, Path>> packages = new HashMap<>();
        packageFiles.forEach((name, files) -> packages.put(name, Map.copyOf(files)));
        packageFiles = Map.copyOf(packages);
    }

    /**
     * Tries the full class name without searching enclosing classes.
     *
     * @param fqn the fully qualified type name
     * @return the matching source file, or an empty optional if there is no match
     */
    public Optional<Path> findExactByQualifiedName(String fqn) {
        return Optional.ofNullable(classFiles.get(fqn));
    }

    /**
     * Tries the full name first, then the nearest indexed enclosing class for a nested type.
     *
     * @param fqn the fully qualified type name
     * @return the matching source file, or an empty optional if there is no match
     */
    public Optional<Path> findByQualifiedName(String fqn) {
        String candidate = fqn;

        while (true) {
            Optional<Path> file = findExactByQualifiedName(candidate);

            if (file.isPresent()) {
                return file;
            }

            // Nested types belong to the nearest indexed enclosing class.
            int lastDot = candidate.lastIndexOf('.');

            if (lastDot < 0) {
                return Optional.empty();
            }

            candidate = candidate.substring(0, lastDot);
        }
    }

    /**
     * Looks up a class by its simple name within one package.
     *
     * @param pkg the package name, or an empty string for the default package
     * @param simpleName the unqualified class name
     * @return the matching path, or an empty optional if the package or class is unknown
     */
    public Optional<Path> findInPackage(String pkg, String simpleName) {
        return Optional.ofNullable(classesInPackage(pkg).get(simpleName));
    }

    /**
     * Exposes one package’s classes without allowing changes to the index.
     *
     * @param pkg the package name, or an empty string for the default package
     * @return an immutable mapping of simple names to paths, empty for an unknown package
     */
    public Map<String, Path> classesInPackage(String pkg) {
        return packageFiles.getOrDefault(pkg, Map.of());
    }
}
