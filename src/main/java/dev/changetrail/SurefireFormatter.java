package dev.changetrail;

import java.io.File;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;

public class SurefireFormatter implements OutputFormatter {

    private static final Path TEST_ROOT = Path.of("src/test/java");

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
