package dev.changetrail.cli;

import dev.changetrail.change.IgnoreRules;
import dev.changetrail.resolve.ResolverType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Validates arguments and applies the defaults for omitted command-line options.
 */
public final class CliOptionsParser {

    /**
     * Usage text printed after a command-line validation error.
     */
    public static final String USAGE =
            "Usage: ChangeTrail <project-directory> <changed-file> [<changed-file>...]"
                    + " [--resolver regex|javaparser] [--format text|surefire|json] [--no-fallback] [--ignore <glob>]..."
                    + System.lineSeparator()
                    + "       ChangeTrail <project-directory> --since <ref>"
                    + " [--resolver regex|javaparser] [--format text|surefire|json] [--no-fallback] [--ignore <glob>]..."
                    + System.lineSeparator()
                    + "       --resolver may appear anywhere after the project directory"
                    + " (default: javaparser)"
                    + System.lineSeparator()
                    + "       --format may appear anywhere after the project directory"
                    + " (default: text)"
                    + System.lineSeparator()
                    + "       --no-fallback ignores other and deleted files"
                    + System.lineSeparator()
                    + "       --ignore <glob> adds a project-relative ignore pattern (repeatable)";

    private final String[] args;
    private final List<String> changedFiles = new ArrayList<>();
    private final List<String> ignoreGlobs = new ArrayList<>();
    private int next = 1;
    private String sinceRef;
    private ResolverType resolver;
    private CliOptions.Format format;
    private boolean noFallback;

    private CliOptionsParser(String[] args) {
        this.args = args;
    }

    /**
     * Accepts either explicit files or a Git reference and fills in omitted options.
     *
     * @param args command-line words starting with the project directory
     * @return validated settings with files and ignore patterns in their original order
     * @throws IllegalArgumentException if the change source or any option is invalid
     */
    public static CliOptions parse(String[] args) {
        if (args.length < 2 || args[0].startsWith("--")) {
            throw new IllegalArgumentException("Project directory and change source required");
        }

        return new CliOptionsParser(args).readOptions();
    }

    private CliOptions readOptions() {
        while (next < args.length) {
            String argument = args[next++];
            readArgument(argument);
        }

        validateChangeSource();
        return new CliOptions(
                args[0], changedFiles, Optional.ofNullable(sinceRef),
                resolver == null ? ResolverType.JAVAPARSER : resolver,
                format == null ? CliOptions.Format.TEXT : format,
                noFallback, ignoreGlobs
        );
    }

    private void readArgument(String argument) {
        switch (argument) {
            case "--since" -> {
                rejectDuplicate(argument, sinceRef != null);
                sinceRef = requireValue(argument);
            }
            case "--resolver" -> {
                rejectDuplicate(argument, resolver != null);
                resolver = parseResolver(requireValue(argument));
            }
            case "--format" -> {
                rejectDuplicate(argument, format != null);
                format = parseFormat(requireValue(argument));
            }
            case "--no-fallback" -> {
                rejectDuplicate(argument, noFallback);
                noFallback = true;
            }
            case "--ignore" -> addIgnoreGlob(requireValue(argument));
            default -> addChangedFile(argument);
        }
    }

    private static void rejectDuplicate(String option, boolean alreadySeen) {
        if (alreadySeen) {
            throw new IllegalArgumentException("Duplicate " + option);
        }
    }

    private String requireValue(String option) {
        if (next >= args.length || args[next].isBlank() || args[next].startsWith("-")) {
            throw new IllegalArgumentException("Missing value for " + option);
        }

        return args[next++];
    }

    private void addIgnoreGlob(String glob) {
        IgnoreRules.compileGlob(glob);
        ignoreGlobs.add(glob);
    }

    private void addChangedFile(String argument) {
        if (argument.startsWith("--")) {
            throw new IllegalArgumentException("Unknown option: " + argument);
        }

        changedFiles.add(argument);
    }

    private void validateChangeSource() {
        if (sinceRef != null && !changedFiles.isEmpty()) {
            throw new IllegalArgumentException("Cannot combine --since with changed files");
        }

        if (sinceRef == null && changedFiles.isEmpty()) {
            throw new IllegalArgumentException("Changed files or --since required");
        }
    }

    private static ResolverType parseResolver(String value) {
        return switch (value) {
            case "regex" -> ResolverType.REGEX;
            case "javaparser" -> ResolverType.JAVAPARSER;
            default -> throw new IllegalArgumentException("Unknown resolver: " + value);
        };
    }

    private static CliOptions.Format parseFormat(String value) {
        return switch (value) {
            case "text" -> CliOptions.Format.TEXT;
            case "surefire" -> CliOptions.Format.SUREFIRE;
            case "json" -> CliOptions.Format.JSON;
            default -> throw new IllegalArgumentException("Unknown format: " + value);
        };
    }
}
