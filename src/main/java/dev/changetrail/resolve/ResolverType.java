package dev.changetrail.resolve;

/**
 * Identifies the strategy used to discover dependencies between Java files.
 */
public enum ResolverType {
    /** Import and same-package text matching. */
    REGEX,
    /** Syntax tree analysis with a per-file regex fallback. */
    JAVAPARSER;

    /**
     * Creates a fresh resolver so separate analyses do not share parser state.
     *
     * @return a new instance of the selected dependency resolver
     */
    public DependencyResolver create() {
        return switch (this) {
            case REGEX -> new RegexResolver();
            case JAVAPARSER -> new JavaParserResolver();
        };
    }
}
