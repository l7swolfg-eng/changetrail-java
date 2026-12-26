package dev.changetrail.resolve;

import dev.changetrail.graph.DependencyGraph;
import dev.changetrail.graph.DependencyGraphBuilder;
import dev.changetrail.graph.JavaFileScanner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class JavaParserResolverTest {

    @TempDir
    Path tempDir;

    @Test
    void resolvesWildcardImports() throws IOException {
        Path widget = write("types", "Widget", "public class Widget {}");

        Path consumer = write("client", "Consumer", """
                import types.*;

                public class Consumer {
                    Widget widget;
                }
                """);

        assertDependencies(consumer, Set.of(), Set.of(widget));
    }

    @Test
    void resolvesFullyQualifiedNamesUsedInline() throws IOException {
        Path widget = write("types", "Widget", "public class Widget {}");

        Path consumer = write("client", "Consumer", """
                public class Consumer {
                    types.Widget widget;
                }
                """);

        assertDependencies(consumer, Set.of(), Set.of(widget));
    }

    @Test
    void resolvesImportedNestedClassesToTheirOwningFile() throws IOException {
        Path outer = write("com.x", "Outer", """
                public class Outer {
                    public static class Inner {}
                }
                """);

        Path consumer = write("client", "Consumer", """
                import com.x.Outer.Inner;

                public class Consumer {
                    Inner value;
                }
                """);

        assertDependencies(consumer, Set.of(), Set.of(outer));
    }

    @Test
    void singleTypeImportShadowsSamePackageClass() throws IOException {
        Path local = write("client", "Widget", "public class Widget {}");
        Path imported = write("types", "Widget", "public class Widget {}");

        Path consumer = write("client", "Consumer", """
                import types.Widget;

                public class Consumer {
                    Widget value;
                }
                """);

        assertDependencies(
                consumer, Set.of(local, imported), Set.of(imported)
        );
    }

    @Test
    void externalSingleTypeImportAlsoShadowsSamePackageClass() throws IOException {
        Path local = write("client", "Widget", "public class Widget {}");

        Path consumer = write("client", "Consumer", """
                import external.Widget;

                public class Consumer {
                    Widget value;
                    java.lang.String label;
                }
                """);

        assertDependencies(consumer, Set.of(local), Set.of());
    }

    @Test
    void samePackageClassTakesPrecedenceOverWildcardImport() throws IOException {
        Path local = write("client", "Widget", "public class Widget {}");
        write("types", "Widget", "public class Widget {}");

        Path consumer = write("client", "Consumer", """
                import types.*;

                public class Consumer {
                    Widget value;
                }
                """);

        assertDependencies(consumer, Set.of(local), Set.of(local));
    }

    @Test
    void includesAllAmbiguousWildcardCandidates() throws IOException {
        Path first = write("first", "Widget", "public class Widget {}");
        Path second = write("second", "Widget", "public class Widget {}");

        Path consumer = write("client", "Consumer", """
                import first.*;
                import second.*;

                public class Consumer {
                    Widget value;
                }
                """);

        assertDependencies(consumer, Set.of(), Set.of(first, second));
    }

    @Test
    void fallsBackToRegexWhenParsingFails() throws IOException {
        Path imported = write("types", "Widget", "public class Widget {}");
        write("more", "Extra", "public class Extra {}");

        Path consumer = write("client", "Consumer", """
                import types.Widget;
                import more.*;

                public class Consumer {
                    Widget widget;
                    Extra extra;
                    void broken( {
                }
                """);

        assertDependencies(consumer, Set.of(imported), Set.of(imported));
    }

    @Test
    void agreesOnNormalImports() throws IOException {
        Path widget = write("types", "Widget", "public class Widget {}");

        Path consumer = write("client", "Consumer", """
                import types.Widget;

                public class Consumer {
                    Widget value;
                }
                """);

        assertDependencies(consumer, Set.of(widget), Set.of(widget));
    }

    @Test
    void agreesOnSamePackageReferences() throws IOException {
        Path widget = write("client", "Widget", "public class Widget {}");

        Path consumer = write("client", "Consumer", """
                public class Consumer {
                    Widget value;
                }
                """);

        assertDependencies(consumer, Set.of(widget), Set.of(widget));
    }

    @Test
    void agreesOnSingleAndWildcardStaticImports() throws IOException {
        Path constants = write("types", "Constants", """
                public class Constants {
                    public static final int VALUE = 1;
                }
                """);

        Path helpers = write("types", "Helpers", """
                public class Helpers {
                    public static int another() { return 2; }
                }
                """);

        Path consumer = write("client", "Consumer", """
                import static types.Constants.VALUE;
                import static types.Helpers.*;

                public class Consumer {
                    int value = VALUE + another();
                }
                """);

        Set<Path> expected = Set.of(constants, helpers);
        assertDependencies(consumer, expected, expected);
    }

    @Test
    void resolvesPartiallyQualifiedNestedTypeNames() throws IOException {
        Path outer = write("com.x", "Outer", """
                public class Outer {
                    public static class Inner {}
                }
                """);

        Path consumer = write("client", "Consumer", """
                import com.x.*;

                public class Consumer {
                    Outer.Inner value;
                }
                """);

        assertDependencies(consumer, Set.of(), Set.of(outer));
    }

    @Test
    void ignoresDefaultPackageClassesFromNamedPackages() throws IOException {
        write("", "Outer", """
                public class Outer {
                    public static class Inner {}
                }
                """);

        Path local = write("client", "Outer", """
                public class Outer {
                    public static class Inner {}
                }
                """);

        Path consumer = write("client", "Consumer", """
                public class Consumer {
                    Outer.Inner value;
                }
                """);

        assertDependencies(consumer, Set.of(local), Set.of(local));
    }

    @Test
    void resolvesNestedStaticImportOwners() throws IOException {
        Path outer = write("types", "Outer", """
                public class Outer {
                    public static class Inner {
                        public static final int VALUE = 1;
                    }
                }
                """);

        Path consumer = write("client", "Consumer", """
                import static types.Outer.Inner.VALUE;

                public class Consumer {
                    int value = VALUE;
                }
                """);

        assertDependencies(consumer, Set.of(), Set.of(outer));
    }

    @Test
    void collectsTypeReferencesAcrossTheAst() throws IOException {
        Set<Path> expected = new HashSet<>();

        for (String name : Set.of(
                "FieldType", "LocalType", "ParamType", "ReturnType", "GenericType",
                "BaseType", "ConstructedType", "CastType", "PatternType", "LiteralType"
        )) {
            expected.add(write("types", name, "public class " + name + " {}"));
        }

        expected.add(write("types", "Contract", "public interface Contract {}"));
        expected.add(write("types", "Marker", "public @interface Marker {}"));

        expected.add(write("types", "StaticCallType", """
                public class StaticCallType {
                    public static void call() {}
                }
                """));

        expected.add(write("types", "MethodRefType", """
                public class MethodRefType {
                    public static void run() {}
                }
                """));

        expected.add(write("types", "StaticFieldType", """
                public class StaticFieldType {
                    public static final int VALUE = 1;
                }
                """));

        Path consumer = write("client", "Consumer", """
                import types.*;

                @Marker
                public class Consumer extends BaseType implements Contract {
                    FieldType field;
                    java.util.List<GenericType> values;

                    ReturnType method(ParamType param, Object value) {
                        LocalType local = null;
                        Object created = new ConstructedType();
                        Object cast = (CastType) value;
                        boolean matches = value instanceof PatternType pattern;
                        StaticCallType.call();
                        Runnable action = MethodRefType::run;
                        Class<?> literal = LiteralType.class;
                        int constant = StaticFieldType.VALUE;
                        return null;
                    }
                }
                """);

        assertDependencies(consumer, Set.of(), expected);
    }

    @Test
    void resolvesFullyQualifiedStaticCallsFieldsAndMethodReferences() throws IOException {
        Path calls = write("types", "Calls", """
                public class Calls {
                    public static void run() {}
                }
                """);

        Path constants = write("types", "Constants", """
                public class Constants {
                    public static final int VALUE = 1;
                }
                """);

        Path references = write("types", "References", """
                public class References {
                    public static void run() {}
                }
                """);

        Path consumer = write("client", "Consumer", """
                public class Consumer {
                    void method() {
                        types.Calls.run();
                        int value = types.Constants.VALUE;
                        Runnable action = types.References::run;
                    }
                }
                """);

        assertDependencies(consumer, Set.of(), Set.of(calls, constants, references));
    }

    @Test
    void parsesJava21RecordPatterns() throws IOException {
        Path box = write("types", "Box", "public record Box(String text) {}");

        Path consumer = write("client", "Consumer", """
                import types.*;

                public class Consumer {
                    int length(Object value) {
                        return switch (value) {
                            case Box(String text) -> text.length();
                            default -> 0;
                        };
                    }
                }
                """);

        assertDependencies(consumer, Set.of(), Set.of(box));
    }

    private Path write(String pkg, String name, String declaration) throws IOException {
        Path directory = Files.createDirectories(
                tempDir.resolve(pkg.replace('.', '/'))
        );
        Path file = directory.resolve(name + ".java");

        String packageDeclaration = pkg.isEmpty() ? "" : "package " + pkg + ";\n\n";
        Files.writeString(file, packageDeclaration + declaration);
        return file;
    }

    private void assertDependencies(
            Path consumer,
            Set<Path> expectedRegex,
            Set<Path> expectedParser
    ) throws IOException {
        assertEquals(expectedRegex, dependenciesOf(consumer, new RegexResolver()));
        assertEquals(expectedParser, dependenciesOf(consumer, new JavaParserResolver()));
    }

    private Set<Path> dependenciesOf(Path consumer, DependencyResolver resolver)
            throws IOException {
        DependencyGraph graph = DependencyGraphBuilder.build(tempDir, resolver);
        Set<Path> dependencies = new HashSet<>();

        for (Path file : JavaFileScanner.findJavaFiles(tempDir)) {
            if (graph.getDependents(file).contains(consumer)) {
                dependencies.add(file);
            }
        }

        return dependencies;
    }
}
