package dev.changetrail.output;

import dev.changetrail.analysis.AnalysisResult;

import java.io.PrintStream;

/**
 * Writes a test selection in a form a person or a build tool can use.
 */
public interface OutputFormatter {

    /**
     * Writes the selection without running tests or closing the caller’s stream.
     *
     * @param result the completed analysis
     * @param out the destination for results, separate from diagnostic messages
     */
    void format(AnalysisResult result, PrintStream out);
}
