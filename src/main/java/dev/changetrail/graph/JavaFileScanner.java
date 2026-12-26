package dev.changetrail.graph;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Finds Java files under a directory, including its subdirectories, in sorted path order.
 */
public class JavaFileScanner {

    /**
     * Creates a scanner with no cached paths. Each scan reads the current directory tree.
     */
    public JavaFileScanner() {
    }

    /**
     * Walks the directory tree and collects regular files ending in {@code .java}.
     *
     * @param directory the directory to scan, including its subdirectories
     * @return the matching paths in sorted order, or an empty list for no matches
     * @throws IllegalArgumentException if the starting path is not a directory
     * @throws IOException if the walk fails to open or visit a directory
     */
    public static List<Path> findJavaFiles(Path directory) throws IOException {

        if (!Files.isDirectory(directory)) {
            throw new IllegalArgumentException("Invalid directory: " + directory);
        }

        try (Stream<Path> paths = Files.walk(directory)) {
            return paths
                    .filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".java"))
                    .sorted()
                    .toList();
        } catch (UncheckedIOException e) {
            // Files.walk may fail later, while the stream visits subdirectories.
            throw e.getCause();
        }
    }
}
