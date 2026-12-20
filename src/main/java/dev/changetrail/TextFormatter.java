package dev.changetrail;

import java.io.PrintStream;
import java.nio.file.Path;

public class TextFormatter implements OutputFormatter {

    @Override
    public void format(AnalysisResult result, PrintStream out) {
        if (result.changedFiles().isEmpty()) {
            out.println("No Java files changed.");
            return;
        }

        out.println("\nChangeTrail - Test Impact Analysis");

        out.println(result.changedFiles().size() == 1
                ? "\nChanged file:" : "\nChanged files:");

        for (Path file : result.changedFiles()) {
            out.println("  " + file);
        }

        out.println("\nAffected files:");
        for (Path file : result.affectedFiles()) {
            out.println("  " + file);
        }

        out.println("\nAffected test files:");
        for (Path file : result.affectedTests()) {
            out.println("  " + file);
        }

        out.println("\nTotal affected tests: " + result.affectedTests().size());
    }
}
