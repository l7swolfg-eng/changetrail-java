package dev.changetrail;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

// Keep changes that cannot be analyzed so the caller can select tests safely.
public record ChangeSet(
        List<Path> javaFiles,
        List<Path> otherFiles,
        List<Path> deletedFiles
) {

    public ChangeSet {
        javaFiles = List.copyOf(javaFiles);
        otherFiles = List.copyOf(otherFiles);
        deletedFiles = List.copyOf(deletedFiles);
    }

    static boolean isAnalyzableJavaFile(Path projectRoot, Path file) {
        return Files.isRegularFile(file)
                && file.toString().endsWith(".java")
                && (file.startsWith(projectRoot.resolve("src/main/java"))
                        || file.startsWith(projectRoot.resolve("src/test/java")));
    }
}
