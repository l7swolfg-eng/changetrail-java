package dev.changetrail.resolve;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;

/**
 * Matches references in one Java source file to other files in the same project.
 */
public interface DependencyResolver {

    /**
     * Identifies the files this source depends on directly. The graph follows indirect
     * dependencies.
     *
     * @param file the Java source file to read
     * @param index the class and package index for the project
     * @return the referenced project paths, excluding the source file itself
     * @throws IOException if the source file cannot be read
     */
    Set<Path> resolveDependencies(
            Path file,
            ProjectIndex index
    ) throws IOException;
}
