package dev.changetrail.analysis;

import dev.changetrail.resolve.DependencyResolver;
import dev.changetrail.resolve.ResolverType;

import java.util.List;

/**
 * Specifies how to resolve dependencies, ignore files, and handle changes outside the graph.
 *
 * @param resolver the dependency resolution strategy
 * @param ignoreGlobs project-relative patterns for paths to skip
 * @param noFallback whether to skip unsupported changes instead of selecting all tests
 */
public record AnalysisOptions(
        ResolverType resolver,
        List<String> ignoreGlobs,
        boolean noFallback
) {

    /**
     * Copies the ignore patterns so callers can reuse their original list.
     *
     * @param resolver the dependency resolution strategy
     * @param ignoreGlobs project-relative patterns for paths to skip
     * @param noFallback whether to skip unsupported changes instead of selecting all tests
     * @throws NullPointerException if a list or one of its elements is null
     */
    public AnalysisOptions {
        ignoreGlobs = List.copyOf(ignoreGlobs);
    }

    /**
     * Creates a fresh resolver so separate analyses do not share parser state.
     *
     * @return a new instance of the selected dependency resolver
     */
    public DependencyResolver createResolver() {
        return resolver.create();
    }
}
