package dev.changetrail.resolve;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ProjectIndexTest {

    private final Path outer = Path.of("com/x/Outer.java");
    private final Path service = Path.of("com/x/Service.java");
    private final Path defaultClass = Path.of("DefaultClass.java");

    private final ProjectIndex index = new ProjectIndex(
            Map.of(
                    "com.x.Outer", outer,
                    "com.x.Service", service,
                    "DefaultClass", defaultClass
            ),
            Map.of(
                    "com.x", Map.of("Outer", outer, "Service", service),
                    "", Map.of("DefaultClass", defaultClass)
            )
    );

    @Test
    void keepsASnapshotWhenTheOriginalMapsChange() {
        Map<String, Path> classes = new HashMap<>(index.classFiles());
        Map<String, Map<String, Path>> packages = new HashMap<>();
        index.packageFiles().forEach((name, files) -> packages.put(name, new HashMap<>(files)));

        ProjectIndex snapshot = new ProjectIndex(classes, packages);
        classes.clear();
        packages.values().forEach(Map::clear);
        packages.clear();

        assertEquals(index, snapshot);
    }

    @Test
    void preventsChangesThroughTheReturnedMaps() {
        Path file = Path.of("Service.java");
        Map<String, Path> files = new HashMap<>(Map.of("Service", file));
        ProjectIndex snapshot = new ProjectIndex(
                new HashMap<>(Map.of("shop.Service", file)),
                new HashMap<>(Map.of("shop", files))
        );

        assertThrows(UnsupportedOperationException.class, () -> snapshot.classFiles().clear());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.packageFiles().clear());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.packageFiles().get("shop").clear());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.classesInPackage("shop").clear());
    }

    @Test
    void findsExactQualifiedName() {
        assertEquals(Optional.of(service), index.findByQualifiedName("com.x.Service"));
    }

    @Test
    void resolvesNestedClassesToEnclosingFile() {
        assertEquals(Optional.of(outer), index.findByQualifiedName("com.x.Outer.Inner"));
        assertEquals(Optional.of(outer), index.findByQualifiedName("com.x.Outer.Inner.Deep"));
        assertEquals(Optional.of(defaultClass), index.findByQualifiedName("DefaultClass.Inner"));
    }

    @Test
    void prefersExactMatchAndLongestKnownPrefix() {
        Path inner = Path.of("com/x/Outer/Inner.java");

        ProjectIndex nestedIndex = new ProjectIndex(
                Map.of(
                        "com.x.Outer", outer,
                        "com.x.Outer.Inner", inner
                ),
                Map.of(
                        "com.x", Map.of("Outer", outer),
                        "com.x.Outer", Map.of("Inner", inner)
                )
        );

        assertEquals(Optional.of(inner), nestedIndex.findByQualifiedName("com.x.Outer.Inner"));
        assertEquals(Optional.of(inner), nestedIndex.findByQualifiedName("com.x.Outer.Inner.Deep"));
    }

    @Test
    void returnsEmptyForUnknownQualifiedNames() {
        assertTrue(index.findByQualifiedName("com.x.Missing").isEmpty());

        // A prefix must end at a dot, not in the middle of a class name.
        assertTrue(index.findByQualifiedName("com.x.Outermost.Inner").isEmpty());
    }

    @Test
    void exactLookupDoesNotResolveNestedClasses() {
        assertEquals(Optional.of(outer), index.findExactByQualifiedName("com.x.Outer"));
        assertTrue(index.findExactByQualifiedName("com.x.Outer.Inner").isEmpty());
    }

    @Test
    void findsClassesByPackageAndSimpleName() {
        assertEquals(Optional.of(outer), index.findInPackage("com.x", "Outer"));
        assertEquals(Optional.of(defaultClass), index.findInPackage("", "DefaultClass"));
        assertTrue(index.findInPackage("com.x", "Missing").isEmpty());
        assertTrue(index.findInPackage("com.unknown", "Outer").isEmpty());
    }

    @Test
    void listsClassesInPackage() {
        assertEquals(
                Map.of("Outer", outer, "Service", service),
                index.classesInPackage("com.x")
        );

        assertEquals(
                Map.of("DefaultClass", defaultClass),
                index.classesInPackage("")
        );

        assertTrue(index.classesInPackage("com.unknown").isEmpty());
    }
}
