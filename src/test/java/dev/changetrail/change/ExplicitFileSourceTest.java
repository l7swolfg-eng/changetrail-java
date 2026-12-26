package dev.changetrail.change;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ExplicitFileSourceTest {

    @TempDir
    Path tempDir;

    @Test
    void resolvesRelativeAndAbsolutePathsWithoutDuplicates() throws IOException {
        Path first = write("src/main/java/First.java");
        Path second = write("src/test/java/Second.java");

        ChangeSource source = new ExplicitFileSource(List.of(
                "src/test/java/Second.java",
                first.toString(),
                "./src/test/java/Second.java"
        ));

        assertEquals(new ChangeSet(List.of(second, first), List.of(), List.of()),
                source.getChangedFiles(tempDir));
    }

    @Test
    void separatesOtherFilesFromAnalyzableJavaFiles() throws IOException {
        Path java = write("src/main/java/Service.java");
        Path pom = write("pom.xml");
        Path outside = write("Outside.java");
        Path resource = write("src/main/resources/config.properties");

        ChangeSource source = new ExplicitFileSource(List.of(
                "pom.xml", java.toString(), "Outside.java",
                resource.toString(), "./pom.xml"
        ));

        assertEquals(new ChangeSet(
                List.of(java), List.of(pom, outside, resource), List.of()
        ), source.getChangedFiles(tempDir));
    }

    @Test
    void rejectsMissingExplicitFilesRatherThanTreatingThemAsDeleted() throws IOException {
        write("pom.xml");

        ChangeSource source = new ExplicitFileSource(List.of("pom.xml", "Missing.java"));

        assertEquals("Invalid Java file: Missing.java", assertThrows(
                IllegalArgumentException.class, () -> source.getChangedFiles(tempDir)
        ).getMessage());
    }

    private Path write(String name) throws IOException {
        Path file = tempDir.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.createFile(file);
    }
}
