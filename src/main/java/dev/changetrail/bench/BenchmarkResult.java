package dev.changetrail.bench;

import dev.changetrail.resolve.ResolverType;

import java.util.Map;
import java.util.Set;

record BenchmarkResult(
        String className,
        String method,
        boolean compiled,
        Set<String> failingTests,
        Map<ResolverType, Selection> selections
) {
    BenchmarkResult {
        failingTests = Set.copyOf(failingTests);
        selections = Map.copyOf(selections);
    }

    record Selection(int selectedCount, int totalTests, Set<String> missedTests) {
        Selection {
            missedTests = Set.copyOf(missedTests);
        }
    }
}
