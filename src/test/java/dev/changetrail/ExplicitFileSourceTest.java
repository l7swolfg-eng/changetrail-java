package dev.changetrail;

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
        Path first = Files.createFile(tempDir.resolve("First.java"));
        Path second = Files.createFile(tempDir.resolve("Second.java"));

        ChangeSource source = new ExplicitFileSource(List.of(
                "Second.java",
                first.toString(),
                "./Second.java"
        ));

        assertEquals(
                List.of(second, first),
                source.getChangedFiles(tempDir)
        );
    }

    @Test
    void leavesFileValidationToTheCaller() throws IOException {
        ChangeSource source = new ExplicitFileSource(List.of(
                "pom.xml",
                "Missing.java"
        ));

        assertEquals(
                List.of(
                        tempDir.resolve("pom.xml"),
                        tempDir.resolve("Missing.java")
                ),
                source.getChangedFiles(tempDir)
        );
    }
}
