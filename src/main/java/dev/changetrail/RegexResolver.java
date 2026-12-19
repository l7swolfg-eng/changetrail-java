package dev.changetrail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public class RegexResolver implements DependencyResolver {

    @Override
    public Set<Path> resolveDependencies(
            Path file,
            Map<String, Path> classFiles,
            Map<String, Map<String, Path>> packageFiles
    ) throws IOException {

        Set<Path> dependencies = new HashSet<>();

        // First, handle explicitly imported classes.
        for (String imported : JavaImportScanner.findImports(file)) {
            Path dependency = classFiles.get(imported);

            if (dependency != null && !dependency.equals(file)) {
                dependencies.add(dependency);
            }
        }

        // Also look for references to classes in the same package.
        String packageName = JavaPackageScanner.findPackage(file).orElse("");
        String source = JavaSourceSanitizer.stripNonCode(
                Files.readString(file)
        );

        Map<String, Path> samePackage = packageFiles.getOrDefault(
                packageName, Map.of()
        );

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
