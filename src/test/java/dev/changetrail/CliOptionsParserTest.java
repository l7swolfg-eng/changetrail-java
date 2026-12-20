package dev.changetrail;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class CliOptionsParserTest {

    @Test
    void parsesExplicitFilesWithDefaultResolver() {
        CliOptions options = parse("project", "First.java", "Second.java");

        assertEquals("project", options.projectDirectory());
        assertEquals(List.of("First.java", "Second.java"), options.changedFiles());
        assertEquals(Optional.empty(), options.sinceRef());
        assertEquals(CliOptions.Resolver.JAVAPARSER, options.resolver());
    }

    @Test
    void parsesSinceWithDefaultResolver() {
        CliOptions options = parse("project", "--since", "main");

        assertEquals("project", options.projectDirectory());
        assertEquals(List.of(), options.changedFiles());
        assertEquals(Optional.of("main"), options.sinceRef());
        assertEquals(CliOptions.Resolver.JAVAPARSER, options.resolver());
    }

    @Test
    void acceptsResolverBeforeBetweenAndAfterChangedFiles() {
        CliOptions expected = new CliOptions(
                "project",
                List.of("First.java", "Second.java"),
                Optional.empty(),
                CliOptions.Resolver.REGEX
        );

        assertEquals(expected, parse(
                "project", "--resolver", "regex", "First.java", "Second.java"
        ));

        assertEquals(expected, parse(
                "project", "First.java", "--resolver", "regex", "Second.java"
        ));

        assertEquals(expected, parse(
                "project", "First.java", "Second.java", "--resolver", "regex"
        ));
    }

    @Test
    void acceptsResolverBeforeOrAfterSince() {
        CliOptions expected = new CliOptions(
                "project",
                List.of(),
                Optional.of("HEAD~1"),
                CliOptions.Resolver.REGEX
        );

        assertEquals(expected, parse(
                "project", "--resolver", "regex", "--since", "HEAD~1"
        ));

        assertEquals(expected, parse(
                "project", "--since", "HEAD~1", "--resolver", "regex"
        ));
    }

    @Test
    void acceptsExplicitJavaParserResolver() {
        CliOptions options = parse(
                "project", "Service.java", "--resolver", "javaparser"
        );

        assertEquals(CliOptions.Resolver.JAVAPARSER, options.resolver());
    }

    @Test
    void rejectsUnknownResolver() {
        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "Service.java", "--resolver", "unknown")
        );

        assertEquals("Unknown resolver: unknown", error.getMessage());
    }

    @Test
    void rejectsMissingResolverValue() {
        assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "Service.java", "--resolver")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "--resolver", "--since", "main")
        );
    }

    @Test
    void rejectsMissingOrInvalidSinceRef() {
        assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "--since")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "--since", " ")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "--since", "--resolver", "regex")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "--since", "-invalid")
        );
    }

    @Test
    void rejectsMissingChangeSource() {
        assertThrows(IllegalArgumentException.class, () -> parse());
        assertThrows(IllegalArgumentException.class, () -> parse("project"));

        assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "--resolver", "regex")
        );
    }

    @Test
    void rejectsSinceCombinedWithExplicitFiles() {
        assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "--since", "main", "Service.java")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "Service.java", "--since", "main")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> parse(
                        "project", "--since", "main",
                        "--resolver", "regex", "Service.java"
                )
        );
    }

    @Test
    void rejectsDuplicateFlags() {
        assertThrows(
                IllegalArgumentException.class,
                () -> parse(
                        "project", "--since", "main", "--since", "HEAD~1"
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> parse(
                        "project", "Service.java",
                        "--resolver", "regex", "--resolver", "javaparser"
                )
        );
    }

    @Test
    void rejectsUnknownOptionsAndResolverBeforeProjectDirectory() {
        assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "Service.java", "--unknown")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> parse("--resolver", "regex", "project", "Service.java")
        );
    }

    @Test
    void createsSelectedResolverAndChangeSource() {
        CliOptions explicit = parse("project", "--resolver", "regex", "Service.java");
        CliOptions since = parse("project", "--since", "main");

        assertInstanceOf(RegexResolver.class, explicit.createResolver());
        assertInstanceOf(ExplicitFileSource.class, explicit.createChangeSource(System.err));

        assertInstanceOf(JavaParserResolver.class, since.createResolver());
        assertInstanceOf(GitDiffSource.class, since.createChangeSource(System.err));
    }

    private CliOptions parse(String... args) {
        return CliOptionsParser.parse(args);
    }
}
