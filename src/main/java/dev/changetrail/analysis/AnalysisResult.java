package dev.changetrail.analysis;

import dev.changetrail.resolve.ResolverType;

import java.nio.file.Path;
import java.util.List;

/**
 * Stores a test selection and the changes that led to it. Paths are relative to the project
 * root when possible.
 *
 * @param changedFiles files considered after filtering
 * @param affectedFiles files affected by the changes, excluding the changed files themselves
 * @param affectedTests test sources to run, including directly changed tests
 * @param resolver the selected dependency resolution strategy
 * @param runAll whether the full suite was selected as a precaution
 * @param fallbackReasons reasons for selecting all tests, empty for a normal selection
 * @param ignoredFiles files excluded by ignore rules or by disabling fallback
 */
public record AnalysisResult(
        List<Path> changedFiles,
        List<Path> affectedFiles,
        List<Path> affectedTests,
        ResolverType resolver,
        boolean runAll,
        List<String> fallbackReasons,
        List<Path> ignoredFiles
) {

    /**
     * Preserves the analysis order by taking a snapshot of each result list.
     *
     * @param changedFiles files considered after filtering
     * @param affectedFiles files affected by the changes, excluding the changed files
     *     themselves
     * @param affectedTests test sources to run, including directly changed tests
     * @param resolver the selected dependency resolution strategy
     * @param runAll whether the full suite was selected as a precaution
     * @param fallbackReasons reasons for selecting all tests, empty for a normal selection
     * @param ignoredFiles files excluded by ignore rules or by disabling fallback
     * @throws NullPointerException if a list or one of its elements is null
     */
    public AnalysisResult {
        changedFiles = List.copyOf(changedFiles);
        affectedFiles = List.copyOf(affectedFiles);
        affectedTests = List.copyOf(affectedTests);
        fallbackReasons = List.copyOf(fallbackReasons);
        ignoredFiles = List.copyOf(ignoredFiles);
    }
}
