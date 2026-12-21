package dev.changetrail;

import java.nio.file.Path;
import java.util.List;

// Formatters share project-relative paths in the same order as the analysis.
public record AnalysisResult(
        List<Path> changedFiles,
        List<Path> affectedFiles,
        List<Path> affectedTests,
        CliOptions.Resolver resolver,
        boolean runAll,
        List<String> fallbackReasons,
        List<Path> ignoredFiles
) {

    public AnalysisResult {
        changedFiles = List.copyOf(changedFiles);
        affectedFiles = List.copyOf(affectedFiles);
        affectedTests = List.copyOf(affectedTests);
        fallbackReasons = List.copyOf(fallbackReasons);
        ignoredFiles = List.copyOf(ignoredFiles);
    }
}
