package dev.changetrail;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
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
