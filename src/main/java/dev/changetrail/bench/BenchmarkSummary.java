package dev.changetrail.bench;

import dev.changetrail.resolve.ResolverType;

import java.util.List;
import java.util.OptionalDouble;

record BenchmarkSummary(
        int classesTried,
        int detectedFaults,
        int undetectedFaults,
        int uncompiledFaults,
        OptionalDouble averageSelectedPercent,
        OptionalDouble safetyRate,
        int totalMissedTests
) {

    static BenchmarkSummary summarize(List<BenchmarkResult> results, ResolverType resolver) {
        int detected = 0;
        int safe = 0;
        int undetected = 0;
        int uncompiled = 0;
        int selectionSamples = 0;
        double selectedPercentSum = 0;
        int missed = 0;

        for (BenchmarkResult result : results) {
            if (!result.compiled()) {
                uncompiled++;
                continue;
            }

            BenchmarkResult.Selection selection = result.selections().get(resolver);
            if (selection.totalTests() > 0) {
                selectedPercentSum += 100.0 * selection.selectedCount() / selection.totalTests();
                selectionSamples++;
            }

            if (result.failingTests().isEmpty()) {
                undetected++;
            } else {
                detected++;
                if (selection.missedTests().isEmpty()) {
                    safe++;
                }
                missed += selection.missedTests().size();
            }
        }

        // An undefined rate must not be mistaken for 100% safety.
        return new BenchmarkSummary(results.size(), detected, undetected, uncompiled,
                selectionSamples == 0 ? OptionalDouble.empty()
                        : OptionalDouble.of(selectedPercentSum / selectionSamples),
                detected == 0 ? OptionalDouble.empty() : OptionalDouble.of(100.0 * safe / detected),
                missed);
    }
}
