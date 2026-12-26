package dev.changetrail.change;

import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.PatternSyntaxException;

/**
 * Applies built-in exclusions and project-relative glob patterns before test selection.
 */
public final class IgnoreRules {

    private final List<PathMatcher> extraMatchers;

    /**
     * Adds caller-supplied patterns to the built-in ignore rules.
     *
     * @param globs project-relative glob patterns, which may also exclude source files
     * @throws IllegalArgumentException if a pattern is malformed
     */
    public IgnoreRules(List<String> globs) {
        extraMatchers = globs.stream().map(IgnoreRules::compileGlob).toList();
    }

    /**
     * Validates one ignore pattern using the default file system’s glob syntax.
     *
     * @param glob the pattern without a {@code glob:} prefix
     * @return a matcher for project-relative paths
     * @throws IllegalArgumentException if the pattern is malformed
     */
    public static PathMatcher compileGlob(String glob) {
        try {
            return FileSystems.getDefault().getPathMatcher("glob:" + glob);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("Invalid ignore glob: " + glob, e);
        }
    }

    /**
     * Applies the ignore rules to every change category, including deleted paths.
     *
     * @param projectRoot the directory used to compute relative paths
     * @param changes the unfiltered changes
     * @return the remaining changes and the paths that were skipped
     */
    public FilteredChanges filter(Path projectRoot, ChangeSet changes) {
        List<Path> ignored = new ArrayList<>();

        // Filter every category, including deletions, before choosing a fallback.
        ChangeSet remaining = new ChangeSet(
                keep(projectRoot, changes.javaFiles(), ignored),
                keep(projectRoot, changes.otherFiles(), ignored),
                keep(projectRoot, changes.deletedFiles(), ignored)
        );

        return new FilteredChanges(remaining, List.copyOf(ignored));
    }

    private List<Path> keep(Path projectRoot, List<Path> files, List<Path> ignored) {
        List<Path> remaining = new ArrayList<>();

        for (Path file : files) {
            if (file.startsWith(projectRoot) && matches(projectRoot.relativize(file))) {
                ignored.add(file);
            } else {
                remaining.add(file);
            }
        }

        return remaining;
    }

    private boolean matches(Path relativePath) {
        // Only a caller-supplied pattern may ignore a file under src/.
        if (!relativePath.startsWith(Path.of("src"))) {
            String name = relativePath.getFileName().toString();

            if (name.endsWith(".md") || name.startsWith("LICENSE")
                    || name.equals(".gitignore") || name.equals(".gitattributes")
                    || (relativePath.getNameCount() > 1 && relativePath.startsWith(Path.of("docs")))) {
                return true;
            }
        }

        // NIO glob syntax uses forward slashes for path separators.
        return extraMatchers.stream().anyMatch(matcher -> matcher.matches(relativePath));
    }

    /**
     * Pairs the remaining changes with the paths excluded by the ignore rules.
     *
     * @param changes changes still eligible for analysis
     * @param ignoredFiles paths removed by the filter, in encounter order
     */
    public record FilteredChanges(ChangeSet changes, List<Path> ignoredFiles) {
    }
}
