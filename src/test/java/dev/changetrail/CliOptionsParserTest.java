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
        assertEquals(CliOptions.Format.TEXT, options.format());
    }

    @Test
    void parsesSinceWithDefaultResolver() {
        CliOptions options = parse("project", "--since", "main");

        assertEquals("project", options.projectDirectory());
        assertEquals(List.of(), options.changedFiles());
        assertEquals(Optional.of("main"), options.sinceRef());
        assertEquals(CliOptions.Resolver.JAVAPARSER, options.resolver());
        assertEquals(CliOptions.Format.TEXT, options.format());
    }

    @Test
    void acceptsResolverBeforeBetweenAndAfterChangedFiles() {
        CliOptions expected = new CliOptions(
                "project",
                List.of("First.java", "Second.java"),
                Optional.empty(),
                CliOptions.Resolver.REGEX,
                CliOptions.Format.TEXT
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
                CliOptions.Resolver.REGEX,
                CliOptions.Format.TEXT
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
        assertEquals(CliOptions.Format.TEXT, options.format());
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

    @Test
    void acceptsAllExplicitFormats() {
        assertEquals(CliOptions.Format.TEXT,
                parse("project", "First.java", "--format", "text").format());
        assertEquals(CliOptions.Format.SUREFIRE,
                parse("project", "First.java", "--format", "surefire").format());
        assertEquals(CliOptions.Format.JSON,
                parse("project", "First.java", "--format", "json").format());
    }

    @Test
    void acceptsFormatBeforeBetweenAndAfterChangedFiles() {
        CliOptions expected = new CliOptions(
                "project", List.of("First.java", "Second.java"),
                Optional.empty(), CliOptions.Resolver.JAVAPARSER,
                CliOptions.Format.JSON
        );

        assertEquals(expected, parse(
                "project", "--format", "json", "First.java", "Second.java"
        ));
        assertEquals(expected, parse(
                "project", "First.java", "--format", "json", "Second.java"
        ));
        assertEquals(expected, parse(
                "project", "First.java", "Second.java", "--format", "json"
        ));
    }

    @Test
    void combinesFormatWithSinceAndResolver() {
        CliOptions expected = new CliOptions(
                "project", List.of(), Optional.of("main"),
                CliOptions.Resolver.REGEX, CliOptions.Format.SUREFIRE
        );

        assertEquals(expected, parse(
                "project", "--format", "surefire", "--since", "main",
                "--resolver", "regex"
        ));
        assertEquals(expected, parse(
                "project", "--resolver", "regex", "--since", "main",
                "--format", "surefire"
        ));
    }

    @Test
    void rejectsUnknownFormat() {
        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "First.java", "--format", "xml")
        );

        assertEquals("Unknown format: xml", error.getMessage());
    }

    @Test
    void rejectsMissingFormatValue() {
        assertEquals("Missing value for --format", assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "First.java", "--format")
        ).getMessage());

        assertThrows(IllegalArgumentException.class,
                () -> parse("project", "--format", "--since", "main"));
        assertThrows(IllegalArgumentException.class,
                () -> parse("project", "First.java", "--format", " "));
    }

    @Test
    void rejectsDuplicateFormat() {
        assertEquals("Duplicate --format", assertThrows(
                IllegalArgumentException.class,
                () -> parse("project", "First.java", "--format", "json",
                        "--format", "text")
        ).getMessage());
    }

    @Test
    void formatDoesNotReplaceTheRequiredChangeSource() {
        assertThrows(IllegalArgumentException.class,
                () -> parse("project", "--format", "json"));
        assertThrows(IllegalArgumentException.class,
                () -> parse("--format", "json", "project", "First.java"));
    }

    @Test
    void createsSelectedFormatter() {
        assertInstanceOf(TextFormatter.class,
                parse("project", "First.java").createFormatter());
        assertInstanceOf(SurefireFormatter.class,
                parse("project", "First.java", "--format", "surefire").createFormatter());
        assertInstanceOf(JsonFormatter.class,
                parse("project", "First.java", "--format", "json").createFormatter());
    }

    private CliOptions parse(String... args) {
        return CliOptionsParser.parse(args);
    }
}
