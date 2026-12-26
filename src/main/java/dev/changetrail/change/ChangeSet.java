package dev.changetrail.change;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Separates changes that the dependency graph can analyze from other changes and deletions.
 *
 * @param javaFiles regular Java files under the main or test source root
 * @param otherFiles other files, including Java files outside those roots
 * @param deletedFiles paths reported as deleted
 */
public record ChangeSet(
        List<Path> javaFiles,
        List<Path> otherFiles,
        List<Path> deletedFiles
) {
    /**
     * Copies each category so later changes to the input lists cannot affect the analysis.
     *
     * @param javaFiles regular Java files under the main or test source root
     * @param otherFiles other files, including Java files outside those roots
     * @param deletedFiles paths reported as deleted
     * @throws NullPointerException if a list or one of its elements is null
     */
    public ChangeSet {
        javaFiles = List.copyOf(javaFiles);
        otherFiles = List.copyOf(otherFiles);
        deletedFiles = List.copyOf(deletedFiles);
    }

    /**
     * Checks whether a file is in a Java source folder that ChangeTrail scans.
     *
     * @param projectRoot the full path to the project folder
     * @param file the full path to the file to check
     * @return true if this is a regular .java file under either source folder
     */
    static boolean isAnalyzableJavaFile(Path projectRoot, Path file) {
        return Files.isRegularFile(file)
                && file.toString().endsWith(".java")
                && (file.startsWith(projectRoot.resolve("src/main/java"))
                        || file.startsWith(projectRoot.resolve("src/test/java")));
    }
}
