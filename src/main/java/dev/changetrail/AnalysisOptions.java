package dev.changetrail;

import java.util.List;

public record AnalysisOptions(
        CliOptions.Resolver resolver,
        List<String> ignoreGlobs,
        boolean noFallback
) {

    public AnalysisOptions {
        ignoreGlobs = List.copyOf(ignoreGlobs);
    }

    public DependencyResolver createResolver() {
        return switch (resolver) {
            case REGEX -> new RegexResolver();
            case JAVAPARSER -> new JavaParserResolver();
        };
    }
}
