package dev.changetrail.bench;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

record BenchmarkOptions(Path projectRoot, String testCommand, int maxClasses, long seed, Path output) {

    static final String USAGE = "Usage: Benchmark <project-dir>"
            + " [--test-command \"<cmd>\"] [--max-classes N] [--seed S] [--out results.csv]";

    static BenchmarkOptions parse(String[] args) {
        if (args.length == 0 || args[0].startsWith("--")) {
            throw new IllegalArgumentException("Project directory required");
        }

        String command = "mvn -q -B test";
        int maxClasses = Integer.MAX_VALUE;
        long seed = 42;
        Path output = Path.of("results.csv");
        Set<String> seen = new HashSet<>();

        for (int i = 1; i < args.length; i++) {
            String flag = args[i];
            if (!Set.of("--test-command", "--max-classes", "--seed", "--out").contains(flag)) {
                throw new IllegalArgumentException("Unknown option: " + flag);
            }
            if (!seen.add(flag)) {
                throw new IllegalArgumentException("Duplicate option: " + flag);
            }
            if (++i == args.length || args[i].isBlank() || args[i].startsWith("--")) {
                throw new IllegalArgumentException("Missing value for " + flag);
            }

            String value = args[i];
            try {
                switch (flag) {
                    case "--test-command" -> command = value;
                    case "--max-classes" -> {
                        maxClasses = Integer.parseInt(value);
                        if (maxClasses <= 0) {
                            throw new IllegalArgumentException("--max-classes must be positive");
                        }
                    }
                    case "--seed" -> seed = Long.parseLong(value);
                    case "--out" -> output = Path.of(value);
                    default -> throw new IllegalStateException(flag);
                }
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid number for " + flag + ": " + value, e);
            }
        }

        return new BenchmarkOptions(Path.of(args[0]), command, maxClasses, seed,
                output.toAbsolutePath().normalize());
    }
}
