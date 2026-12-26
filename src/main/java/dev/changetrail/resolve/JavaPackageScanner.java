package dev.changetrail.resolve;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Reads the package declaration used to index a Java source file.
 */
public class JavaPackageScanner {

    /**
     * Creates a scanner that reads package declarations directly from disk.
     */
    public JavaPackageScanner() {
    }

    /**
     * Reads the package declaration used to qualify the source file’s class name.
     *
     * @param javaFile the Java source file to scan
     * @return the declared package, or an empty optional if none was found
     * @throws IOException if the file cannot be read
     */
    public static Optional<String> findPackage(Path javaFile) throws IOException {

        for (String line : Files.readAllLines(javaFile)) {
            String trimmed = line.trim();

            if (trimmed.startsWith("package ") && trimmed.endsWith(";")) {
                String packageName = trimmed.substring(
                        8, trimmed.length() - 1
                ).trim();

                return Optional.of(packageName);
            }
        }

        return Optional.empty();
    }
}
