package dev.changetrail.output;

import dev.changetrail.analysis.AnalysisResult;

import java.io.File;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;

/**
 * Converts test source paths to a Maven Surefire {@code -Dtest} argument.
 */
public class SurefireFormatter implements OutputFormatter {

    private static final Path TEST_ROOT = Path.of("src/test/java");

    /**
     * Uses the Maven test source root to derive fully qualified class names.
     */
    public SurefireFormatter() {
    }

    /**
     * Writes one sorted {@code -Dtest} argument, or nothing for an empty selection. A
     * full-suite fallback never produces empty output.
     *
     * @param result the completed analysis
     * @param out the destination for results, separate from diagnostic messages
     */
    @Override
    public void format(AnalysisResult result, PrintStream out) {
        List<String> tests = result.affectedTests().stream()
                .map(SurefireFormatter::className)
                .distinct()
                .sorted()
                .toList();

        // Empty output lets the caller skip Maven when no tests are selected.
        if (!tests.isEmpty()) {
            out.println("-Dtest=" + String.join(",", tests));
        } else if (result.runAll()) {
            // An empty selection means skip; force Maven to run even if no files were found.
            out.println("-Dtest=*");
        }
    }

    private static String className(Path file) {
        String relativeName = TEST_ROOT.relativize(file).toString();
        return relativeName.substring(0, relativeName.length() - ".java".length())
                .replace(File.separatorChar, '.');
    }
}
