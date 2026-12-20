package dev.changetrail;

import java.io.PrintStream;

public interface OutputFormatter {

    void format(AnalysisResult result, PrintStream out);
}
