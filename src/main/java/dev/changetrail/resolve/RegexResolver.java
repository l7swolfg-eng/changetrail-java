package dev.changetrail.resolve;


import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Finds dependencies through exact imports and simple class names in the same package.
 */
public class RegexResolver implements DependencyResolver {

    /**
     * Uses import and same-package matching without setting up a Java parser.
     */
    public RegexResolver() {
    }

    /**
     * Checks exact imports and same-package names outside comments and literals.
     *
     * @param file the Java source file to read
     * @param index the class and package index for the project
     * @return the referenced project paths, excluding the source file itself
     * @throws IOException if the source file cannot be read
     */
    @Override
    public Set<Path> resolveDependencies(
            Path file,
            ProjectIndex index
    ) throws IOException {

        Set<Path> dependencies = new HashSet<>();

        // First, handle explicitly imported classes.
        for (String imported : JavaImportScanner.findImports(file)) {
            // Retain exact import matching for the regex resolver.
            Path dependency = index.findExactByQualifiedName(imported)
                    .orElse(null);

            if (dependency != null && !dependency.equals(file)) {
                dependencies.add(dependency);
            }
        }

        // Also look for references to classes in the same package.
        String packageName = JavaPackageScanner.findPackage(file).orElse("");
        String source = JavaSourceSanitizer.stripNonCode(
                Files.readString(file)
        );

        Map<String, Path> samePackage = index.classesInPackage(packageName);

        for (Map.Entry<String, Path> entry : samePackage.entrySet()) {
            String className = entry.getKey();
            Path dependency = entry.getValue();

            // A file should not depend on itself.
            if (dependency.equals(file)) {
                continue;
            }

            // Match the whole class name, not part of another word.
            String pattern = "\\b" + Pattern.quote(className) + "\\b";

            if (Pattern.compile(pattern).matcher(source).find()) {
                dependencies.add(dependency);
            }
        }

        return dependencies;
    }
}
