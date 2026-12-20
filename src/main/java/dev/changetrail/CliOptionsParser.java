package dev.changetrail;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class CliOptionsParser {

    public static final String USAGE =
            "Usage: ChangeTrail <project-directory> <changed-file> [<changed-file>...]"
                    + " [--resolver regex|javaparser] [--format text|surefire|json]"
                    + System.lineSeparator()
                    + "       ChangeTrail <project-directory> --since <ref>"
                    + " [--resolver regex|javaparser] [--format text|surefire|json]"
                    + System.lineSeparator()
                    + "       --resolver may appear anywhere after the project directory"
                    + " (default: javaparser)"
                    + System.lineSeparator()
                    + "       --format may appear anywhere after the project directory"
                    + " (default: text)";

    private CliOptionsParser() {
    }

    public static CliOptions parse(String[] args) {
        if (args.length < 2 || args[0].startsWith("--")) {
            throw new IllegalArgumentException("Project directory and change source required");
        }

        List<String> changedFiles = new ArrayList<>();
        String sinceRef = null;
        CliOptions.Resolver resolver = CliOptions.Resolver.JAVAPARSER;
        boolean resolverSpecified = false;
        CliOptions.Format format = CliOptions.Format.TEXT;
        boolean formatSpecified = false;

        // Consume each flag and its value, leaving positional files in order.
        for (int i = 1; i < args.length; i++) {
            String argument = args[i];

            switch (argument) {
                case "--since" -> {
                    if (sinceRef != null) {
                        throw new IllegalArgumentException("Duplicate --since");
                    }

                    sinceRef = requireValue(args, ++i, "--since");
                }

                case "--resolver" -> {
                    if (resolverSpecified) {
                        throw new IllegalArgumentException("Duplicate --resolver");
                    }

                    String value = requireValue(args, ++i, "--resolver");
                    resolver = parseResolver(value);
                    resolverSpecified = true;
                }

                case "--format" -> {
                    if (formatSpecified) {
                        throw new IllegalArgumentException("Duplicate --format");
                    }

                    String value = requireValue(args, ++i, "--format");
                    format = parseFormat(value);
                    formatSpecified = true;
                }

                default -> {
                    if (argument.startsWith("--")) {
                        throw new IllegalArgumentException("Unknown option: " + argument);
                    }

                    changedFiles.add(argument);
                }
            }
        }

        if (sinceRef != null && !changedFiles.isEmpty()) {
            throw new IllegalArgumentException("Cannot combine --since with changed files");
        }

        if (sinceRef == null && changedFiles.isEmpty()) {
            throw new IllegalArgumentException("Changed files or --since required");
        }

        return new CliOptions(
                args[0], changedFiles, Optional.ofNullable(sinceRef), resolver, format
        );
    }

    private static String requireValue(String[] args, int index, String option) {
        if (index >= args.length || args[index].isBlank() || args[index].startsWith("-")) {
            throw new IllegalArgumentException("Missing value for " + option);
        }

        return args[index];
    }

    private static CliOptions.Resolver parseResolver(String value) {
        return switch (value) {
            case "regex" -> CliOptions.Resolver.REGEX;
            case "javaparser" -> CliOptions.Resolver.JAVAPARSER;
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
