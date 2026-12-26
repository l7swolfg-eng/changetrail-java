package dev.changetrail.change;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Validates and groups paths supplied by the caller without consulting Git.
 */
public class ExplicitFileSource implements ChangeSource {

    private final List<String> fileNames;

    /**
     * Saves a copy of the supplied paths for validation when the project is known.
     *
     * @param fileNames absolute or project-relative paths in input order
     * @throws NullPointerException if the list or a file name is null
     */
    public ExplicitFileSource(List<String> fileNames) {
        this.fileNames = List.copyOf(fileNames);
    }

    /**
     * Validates explicit paths and keeps the first occurrence of each file in its category.
     *
     * @param projectRoot the directory to which change paths are relative
     * @return the categorized changes as normalized absolute paths
     * @throws IllegalArgumentException if an explicit path does not name a regular file
     */
    @Override
    public ChangeSet getChangedFiles(Path projectRoot) {
        Path root = projectRoot.toAbsolutePath().normalize();
        Set<Path> javaFiles = new LinkedHashSet<>();
        Set<Path> otherFiles = new LinkedHashSet<>();

        for (String fileName : fileNames) {
            Path file = root.resolve(fileName).normalize();

            // Explicit paths must exist; unlike Git, they cannot prove a deletion.
            if (!Files.isRegularFile(file)) {
                Path displayPath = root.getRoot().equals(file.getRoot())
                        ? root.relativize(file) : file;
                String prefix = file.toString().endsWith(".java")
                        ? "Invalid Java file: " : "Invalid file: ";
                throw new IllegalArgumentException(prefix + displayPath);
            }

            if (ChangeSet.isAnalyzableJavaFile(root, file)) {
                javaFiles.add(file);
            } else {
                otherFiles.add(file);
            }
        }

        // Keep input order within each category without duplicate paths.
        return new ChangeSet(List.copyOf(javaFiles), List.copyOf(otherFiles), List.of());
    }
}
