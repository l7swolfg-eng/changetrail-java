package dev.changetrail;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;

public interface DependencyResolver {

    // Returns the project files that the given file depends on.
    Set<Path> resolveDependencies(
            Path file,
            ProjectIndex index
    ) throws IOException;
}
