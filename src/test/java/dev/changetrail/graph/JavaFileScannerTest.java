package dev.changetrail.graph;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class JavaFileScannerTest {

    @TempDir
    Path tempDir;

    @Test
    void reportsTraversalFailuresAsCheckedExceptions() throws IOException {
        assumeTrue(Files.getFileStore(tempDir).supportsFileAttributeView(PosixFileAttributeView.class));
        Path blocked = Files.createDirectory(tempDir.resolve("blocked"));
        Set<PosixFilePermission> original = Files.getPosixFilePermissions(blocked);

        try {
            // The walk opens the root before it encounters the unreadable subdirectory.
            Files.setPosixFilePermissions(blocked, Set.of());
            assumeFalse(Files.isReadable(blocked), "This account bypasses directory permissions");

            assertThrows(IOException.class, () -> JavaFileScanner.findJavaFiles(tempDir));
        } finally {
            Files.setPosixFilePermissions(blocked, original);
        }
    }

    @Test
    void findsJavaFilesInNestedDirectories() throws IOException {
        Path nested = Files.createDirectories(tempDir.resolve("src/services"));

        Path first = Files.createFile(tempDir.resolve("Main.java"));
        Path second = Files.createFile(nested.resolve("PaymentService.java"));
        Files.createFile(tempDir.resolve("README.md"));

        List<Path> results = JavaFileScanner.findJavaFiles(tempDir);

        assertEquals(2, results.size());
        assertTrue(results.contains(first));
        assertTrue(results.contains(second));
    }

    @Test
    void rejectsInvalidDirectories() {
        Path missing = tempDir.resolve("missing");

        assertThrows(IllegalArgumentException.class,
                () -> JavaFileScanner.findJavaFiles(missing));
    }
}
