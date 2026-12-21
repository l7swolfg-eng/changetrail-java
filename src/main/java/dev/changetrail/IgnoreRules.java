package dev.changetrail;

import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.PatternSyntaxException;

final class IgnoreRules {

    private final List<PathMatcher> extraMatchers;

    IgnoreRules(List<String> globs) {
        extraMatchers = globs.stream().map(IgnoreRules::compileGlob).toList();
    }

    static PathMatcher compileGlob(String glob) {
        try {
            return FileSystems.getDefault().getPathMatcher("glob:" + glob);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("Invalid ignore glob: " + glob, e);
        }
    }

    FilteredChanges filter(Path projectRoot, ChangeSet changes) {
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

    record FilteredChanges(ChangeSet changes, List<Path> ignoredFiles) {
    }
}
