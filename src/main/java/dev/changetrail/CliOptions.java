package dev.changetrail;

import java.io.PrintStream;
import java.util.List;
import java.util.Optional;

public record CliOptions(
        String projectDirectory,
        List<String> changedFiles,
        Optional<String> sinceRef,
        Resolver resolver
) {

    public enum Resolver {
        REGEX,
        JAVAPARSER
    }

    public CliOptions {
        changedFiles = List.copyOf(changedFiles);
    }

    public ChangeSource createChangeSource(PrintStream err) {
        if (sinceRef.isPresent()) {
            return new GitDiffSource(sinceRef.get(), err);
        }

        return new ExplicitFileSource(changedFiles);
    }

    public DependencyResolver createResolver() {
        return switch (resolver) {
            case REGEX -> new RegexResolver();
            case JAVAPARSER -> new JavaParserResolver();
        };
    }
}
