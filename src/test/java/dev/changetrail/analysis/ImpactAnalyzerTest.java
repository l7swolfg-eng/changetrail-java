package dev.changetrail.analysis;

import dev.changetrail.change.ChangeSet;
import dev.changetrail.resolve.ResolverType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ImpactAnalyzerTest {

    private static final Path SERVICE = Path.of("src/main/java/shop/Service.java");
    private static final Path ORDER = Path.of("src/main/java/shop/Order.java");
    private static final Path ORDER_TEST = Path.of("src/test/java/client/OrderTest.java");
    private static final Path UNRELATED_TEST = Path.of("src/test/java/client/UnrelatedTest.java");
    private static final Path DELETED = Path.of("src/main/java/shop/OldService.java");
    private static final Path POM = Path.of("pom.xml");
    private static final Path README = Path.of("README.md");
    private static final Path CONFIG = Path.of("ci.yml");

    @TempDir
    Path tempDir;

    private final ImpactAnalyzer analyzer = new ImpactAnalyzer();

    @BeforeEach
    void createProject() throws IOException {
        write(SERVICE, "package shop;\npublic class Service {}");
        write(ORDER, "package shop;\npublic class Order { Service service; }");
        write(ORDER_TEST, "package client;\nimport shop.*;\nclass OrderTest { Order order; }");
        write(UNRELATED_TEST, "package client;\nclass UnrelatedTest {}");
        write(POM, "<project/>");
        write(README, "Documentation");
        write(CONFIG, "build: true");
    }

    @Test
    void validatesTheProjectBeforeReadingChanges() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () ->
                analyzer.analyze(tempDir.resolve("missing"), root -> fail("Source should not run"),
                        options(), note -> {}));

        assertEquals("Invalid project directory", error.getMessage());
    }

    @Test
    void selectsTransitiveTestDependenciesWithoutCli() throws IOException {
        AnalysisResult result = analyzer.analyze(tempDir,
                changes(List.of(SERVICE), List.of(), List.of()), options());

        assertEquals(new AnalysisResult(
                List.of(SERVICE), List.of(ORDER, ORDER_TEST), List.of(ORDER_TEST),
                ResolverType.JAVAPARSER, false, List.of(), List.of()
        ), result);
    }

    @Test
    void honorsResolverSelection() throws IOException {
        AnalysisResult result = analyzer.analyze(tempDir,
                changes(List.of(SERVICE), List.of(), List.of()),
                new AnalysisOptions(ResolverType.REGEX, List.of(), false));

        assertEquals(new AnalysisResult(
                List.of(SERVICE), List.of(ORDER), List.of(),
                ResolverType.REGEX, false, List.of(), List.of()
        ), result);
    }

    @Test
    void includesDirectlyChangedTestsWithoutDuplicates() throws IOException {
        AnalysisResult result = analyzer.analyze(tempDir,
                changes(List.of(SERVICE, ORDER_TEST), List.of(), List.of()), options());

        assertEquals(new AnalysisResult(
                List.of(SERVICE, ORDER_TEST), List.of(ORDER), List.of(ORDER_TEST),
                ResolverType.JAVAPARSER, false, List.of(), List.of()
        ), result);
    }

    @Test
    void fallbackIncludesAllTestsAndReasonsAfterIgnoringDocumentation() throws IOException {
        List<String> notes = new ArrayList<>();
        AnalysisResult result = analyzer.analyze(tempDir,
                changes(List.of(SERVICE), List.of(README, POM), List.of(DELETED)),
                options(), notes::add);

        assertEquals(new AnalysisResult(
                List.of(SERVICE, POM, DELETED), List.of(ORDER_TEST, UNRELATED_TEST),
                List.of(ORDER_TEST, UNRELATED_TEST), ResolverType.JAVAPARSER, true,
                List.of("pom.xml changed", "deleted: src/main/java/shop/OldService.java"),
                List.of(README)
        ), result);
        assertEquals(List.of("Note: Ignoring file: README.md"), notes);
    }

    @Test
    void noFallbackAndCustomGlobsPreserveNoteOrderAndAnalyzeRemainingJava() throws IOException {
        List<String> notes = new ArrayList<>();
        AnalysisResult result = analyzer.analyze(tempDir,
                changes(List.of(SERVICE), List.of(README, CONFIG, POM), List.of(DELETED)),
                new AnalysisOptions(ResolverType.JAVAPARSER, List.of("*.yml"), true),
                notes::add);

        assertEquals(new AnalysisResult(
                List.of(SERVICE), List.of(ORDER, ORDER_TEST), List.of(ORDER_TEST),
                ResolverType.JAVAPARSER, false, List.of(),
                List.of(README, CONFIG, POM, DELETED)
        ), result);
        assertEquals(List.of(
                "Note: Ignoring file: README.md",
                "Note: Ignoring file: ci.yml",
                "Note: Ignoring change (--no-fallback): pom.xml changed",
                "Note: Ignoring change (--no-fallback): deleted: src/main/java/shop/OldService.java"
        ), notes);
    }

    @Test
    void emptyChangesDoNotRequireSourceDirectories() throws IOException {
        Path emptyProject = Files.createDirectory(tempDir.resolve("empty-project"));

        AnalysisResult result = analyzer.analyze(emptyProject,
                new ChangeSet(List.of(), List.of(), List.of()), options());

        assertEquals(new AnalysisResult(
                List.of(), List.of(), List.of(), ResolverType.JAVAPARSER,
                false, List.of(), List.of()
        ), result);
    }

    @Test
    void fallbackDoesNotRequireSourceDirectories() throws IOException {
        Path emptyProject = Files.createDirectory(tempDir.resolve("empty-project"));
        Path pom = Files.createFile(emptyProject.resolve(POM));

        AnalysisResult result = analyzer.analyze(emptyProject,
                new ChangeSet(List.of(), List.of(pom), List.of()), options());

        assertEquals(new AnalysisResult(
                List.of(POM), List.of(), List.of(), ResolverType.JAVAPARSER,
                true, List.of("pom.xml changed"), List.of()
        ), result);
    }

    @Test
    void emitsNotesBeforeGraphFailure() throws IOException {
        // A project with tests but no production source root cannot build the graph.
        Path emptyProject = Files.createDirectory(tempDir.resolve("empty-project"));
        Path test = emptyProject.resolve(ORDER_TEST);
        Files.createDirectories(test.getParent());
        Files.writeString(test, "class OrderTest {}");
        Path readme = Files.createFile(emptyProject.resolve(README));
        Path pom = Files.createFile(emptyProject.resolve(POM));
        List<String> notes = new ArrayList<>();

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> analyzer.analyze(emptyProject,
                        new ChangeSet(List.of(test), List.of(readme, pom), List.of()),
                        new AnalysisOptions(ResolverType.JAVAPARSER, List.of(), true),
                        notes::add));

        assertEquals("Invalid directory: " + emptyProject.resolve("src/main/java"), error.getMessage());
        assertEquals(List.of(
                "Note: Ignoring file: README.md",
                "Note: Ignoring change (--no-fallback): pom.xml changed"
        ), notes);
    }

    private AnalysisOptions options() {
        return new AnalysisOptions(ResolverType.JAVAPARSER, List.of(), false);
    }

    private ChangeSet changes(List<Path> javaFiles, List<Path> otherFiles, List<Path> deletedFiles) {
        return new ChangeSet(absolute(javaFiles), absolute(otherFiles), absolute(deletedFiles));
    }

    private List<Path> absolute(List<Path> paths) {
        return paths.stream().map(tempDir::resolve).toList();
    }

    private void write(Path relativePath, String contents) throws IOException {
        Path file = tempDir.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, contents);
    }
}
