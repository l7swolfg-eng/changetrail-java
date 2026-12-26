
package dev.changetrail.graph;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Maps each file to the files that use it, so a change can be traced to affected tests.
 */
public class DependencyGraph {

    // Maps each file to the files that depend on it.
    private final Map<Path, Set<Path>> dependents = new HashMap<>();

    /**
     * Starts with no files or dependency edges.
     */
    public DependencyGraph() {
    }

    /**
     * Includes a file in the graph even if it has no dependencies.
     *
     * @param file the source path to normalize and register
     */
    public void addFile(Path file) {
        dependents.putIfAbsent(file.normalize(), new HashSet<>());
    }

    /**
     * Records a reverse edge so a change to the dependency reaches its caller.
     *
     * @param dependent the file that uses another file
     * @param dependency the file the dependent uses
     */
    public void addDependency(Path dependent, Path dependency) {
        Path dependentFile = dependent.normalize();
        Path dependencyFile = dependency.normalize();

        addFile(dependentFile);
        addFile(dependencyFile);

        dependents.get(dependencyFile).add(dependentFile);
    }

    /**
     * Looks up files that use the given file directly.
     *
     * @param file the dependency to look up
     * @return an immutable set of direct dependents, empty for an unknown file
     */
    public Set<Path> getDependents(Path file) {
        return Set.copyOf(
                dependents.getOrDefault(file.normalize(), Set.of())
        );
    }

    /**
     * Follows reverse edges until every reachable dependent has been visited once.
     *
     * @param changedFile the starting file for the search
     * @return direct and indirect dependents, excluding the starting file even in a cycle
     */
    public Set<Path> getAffectedFiles(Path changedFile) {
        Path start = changedFile.normalize();

        Set<Path> visited = new HashSet<>();
        Queue<Path> queue = new ArrayDeque<>();

        visited.add(start);
        queue.add(start);

        while (!queue.isEmpty()) {
            Path current = queue.remove();

            for (Path dependent : getDependents(current)) {
                if (visited.add(dependent)) {
                    queue.add(dependent);
                }
            }
        }

        visited.remove(start);

        return Set.copyOf(visited);
    }

}
