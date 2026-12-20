package dev.changetrail;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

public record ProjectIndex(
        Map<String, Path> classFiles,
        Map<String, Map<String, Path>> packageFiles
) {

    public Optional<Path> findExactByQualifiedName(String fqn) {
        return Optional.ofNullable(classFiles.get(fqn));
    }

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

    public Optional<Path> findInPackage(String pkg, String simpleName) {
        return Optional.ofNullable(classesInPackage(pkg).get(simpleName));
    }

    public Map<String, Path> classesInPackage(String pkg) {
        return packageFiles.getOrDefault(pkg, Map.of());
    }
}
