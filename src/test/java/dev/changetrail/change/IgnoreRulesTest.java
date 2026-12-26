package dev.changetrail.change;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IgnoreRulesTest {

    @TempDir
    Path root;

    @Test
    void defaultRulesOnlyIgnoreDocumentationAndGitMetadataOutsideSrc() {
        List<Path> ignored = paths("README.md", "nested/notes.md", "LICENSE.txt",
                "nested/LICENSE-APACHE", ".gitignore", "nested/.gitattributes",
                "docs/nested/image.png", "docs/sample.java");
        List<Path> retained = paths("pom.xml", "docs-other/file.txt",
                "src/main/resources/README.md", "src/test/resources/LICENSE",
                "src/main/resources/.gitignore", "src/main/resources/docs/guide.txt",
                "src/main/resources/.gitattributes");

        List<Path> all = java.util.stream.Stream.concat(ignored.stream(), retained.stream()).toList();
        IgnoreRules.FilteredChanges result = new IgnoreRules(List.of()).filter(root,
                new ChangeSet(List.of(), all, List.of()));

        assertEquals(ignored, result.ignoredFiles());
        assertEquals(retained, result.changes().otherFiles());
    }

    @Test
    void filtersDeletedAndAnalyzableChangesWithTheSameRules() {
        Path java = root.resolve("src/main/java/Service.java");
        Path oldDoc = root.resolve("docs/old.txt");
        Path oldClass = root.resolve("src/main/java/Old.java");

        IgnoreRules.FilteredChanges result = new IgnoreRules(List.of("src/main/java/Service.java"))
                .filter(root, new ChangeSet(List.of(java), List.of(), List.of(oldDoc, oldClass)));

        assertEquals(List.of(java, oldDoc), result.ignoredFiles());
        assertEquals(new ChangeSet(List.of(), List.of(), List.of(oldClass)), result.changes());
    }

    @Test
    void singleStarDoesNotCrossDirectoriesAndDoubleStarDoes() {
        List<Path> files = paths("ci.yml", "config/nested/ci.yml", "config/settings.json");
        IgnoreRules.FilteredChanges rootOnly = new IgnoreRules(List.of("*.yml"))
                .filter(root, new ChangeSet(List.of(), files, List.of()));

        assertEquals(paths("ci.yml"), rootOnly.ignoredFiles());
        assertEquals(paths("config/nested/ci.yml", "config/settings.json"),
                rootOnly.changes().otherFiles());

        IgnoreRules.FilteredChanges nested = new IgnoreRules(List.of("config/**/*.yml"))
                .filter(root, new ChangeSet(List.of(), files, List.of()));

        assertEquals(paths("config/nested/ci.yml"), nested.ignoredFiles());
    }

    private List<Path> paths(String... names) {
        return java.util.Arrays.stream(names).map(root::resolve).toList();
    }
}
