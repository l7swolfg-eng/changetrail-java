package dev.changetrail.output;

import dev.changetrail.analysis.AnalysisResult;

import java.io.File;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Writes the analysis as JSON with forward slashes in file paths.
 */
public class JsonFormatter implements OutputFormatter {

    /**
     * Prepares JSON output without binding the formatter to a particular stream.
     */
    public JsonFormatter() {
    }

    /**
     * Writes a JSON object with forward slashes in file paths.
     *
     * @param result the completed analysis
     * @param out the destination for results, separate from diagnostic messages
     */
    @Override
    public void format(AnalysisResult result, PrintStream out) {
        out.println("{");
        out.println("  \"changedFiles\": " + paths(result.changedFiles()) + ",");
        out.println("  \"affectedFiles\": " + paths(result.affectedFiles()) + ",");
        out.println("  \"affectedTests\": " + paths(result.affectedTests()) + ",");
        out.println("  \"resolver\": " + JsonWriter.quote(
                result.resolver().name().toLowerCase(Locale.ROOT)) + ",");
        out.println("  \"runAll\": " + result.runAll() + ",");
        out.println("  \"fallbackReasons\": " + JsonWriter.array(result.fallbackReasons()) + ",");
        out.println("  \"ignoredFiles\": " + paths(result.ignoredFiles()));
        out.println("}");
    }

    private static String paths(List<Path> files) {
        // Replace only the OS separator; a literal backslash on Unix is data.
        return JsonWriter.array(files.stream()
                .map(file -> file.toString().replace(File.separatorChar, '/'))
                .toList());
    }
}
