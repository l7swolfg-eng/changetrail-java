package dev.changetrail.cli;

import dev.changetrail.resolve.ResolverType;

import java.util.List;
import java.util.Optional;

/**
 * Holds the project location, change source, and analysis and output settings for one
 * invocation.
 *
 * @param projectDirectory the directory containing the project
 * @param changedFiles explicit paths in argument order
 * @param sinceRef the Git reference, absent when paths are supplied
 * @param resolver the dependency resolution strategy
 * @param format the requested output representation
 * @param noFallback whether to skip changes that would trigger a full test run
 * @param ignoreGlobs additional project-relative patterns to exclude
 */
public record CliOptions(
        String projectDirectory,
        List<String> changedFiles,
        Optional<String> sinceRef,
        ResolverType resolver,
        Format format,
        boolean noFallback,
        List<String> ignoreGlobs
) {

    /**
     * Specifies how the command line presents the selected tests.
     */
    public enum Format {
        /** Readable lists of changes and tests. */
        TEXT,
        /** A Maven test selection argument. */
        SUREFIRE,
        /** Structured output for scripts. */
        JSON
    }

    /**
     * Copies the file and pattern lists while keeping their command-line order.
     *
     * @param projectDirectory the directory containing the project
     * @param changedFiles explicit paths in argument order
     * @param sinceRef the Git reference, absent when paths are supplied
     * @param resolver the dependency resolution strategy
     * @param format the requested output representation
     * @param noFallback whether to skip changes that would trigger a full test run
     * @param ignoreGlobs additional project-relative patterns to exclude
     * @throws NullPointerException if a list or one of its elements is null
     */
    public CliOptions {
        changedFiles = List.copyOf(changedFiles);
        ignoreGlobs = List.copyOf(ignoreGlobs);
    }
}
