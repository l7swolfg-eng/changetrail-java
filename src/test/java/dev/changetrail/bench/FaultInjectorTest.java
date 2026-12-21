package dev.changetrail.bench;

import com.github.javaparser.ParseProblemException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FaultInjectorTest {

    private static final String FAULT =
            "if (true) throw new RuntimeException(\"changetrail-injected-fault\");";

    @TempDir
    Path tempDir;

    @Test
    void injectsOnlyFirstConcreteMethod() throws IOException {
        String original = """
                package shop;

                public abstract class Service {
                    static { System.out.println("init"); }
                    Service() {}
                    abstract int missing();
                    int first() {
                        // preserve this comment
                        return 1;
                    }
                    int second() {
                        return 2;
                    }
                }
                """;
        Path file = write("Service.java", original);

        try (var fault = FaultInjector.inject(file).orElseThrow()) {
            assertEquals("shop.Service.first", fault.description());
            assertEquals(original.replace("int first() {", "int first() { " + FAULT),
                    Files.readString(file));
        }
    }

    @Test
    void injectsStaticMethod() throws IOException {
        String original = "class Service { static int count() { return 5; } }";
        Path file = write("Service.java", original);

        try (var fault = FaultInjector.inject(file).orElseThrow()) {
            assertEquals("Service.count", fault.description());
            assertEquals(original.replace("count() {", "count() { " + FAULT),
                    Files.readString(file));
        }
    }

    @Test
    void injectsGenericMethod() throws IOException {
        String original = "class Service { <T> T identity(T value) { return value; } }";
        Path file = write("Service.java", original);

        try (var fault = FaultInjector.inject(file).orElseThrow()) {
            assertEquals("Service.identity", fault.description());
            assertEquals(original.replace("identity(T value) {", "identity(T value) { " + FAULT),
                    Files.readString(file));
        }
    }

    @Test
    void skipsClassWithOnlyConstructor() throws IOException {
        String original = "class Service { Service() { System.out.println(1); } }";
        Path file = write("Service.java", original);

        assertTrue(FaultInjector.inject(file).isEmpty());
        assertEquals(original, Files.readString(file));
    }

    @Test
    void skipsInitializersAndMethodsWithoutBodies() throws IOException {
        String original = """
                abstract class Service {
                    static { System.out.println("static initializer"); }
                    { System.out.println("instance initializer"); }
                    abstract int compute();
                    native void call();
                }
                """;
        Path file = write("Service.java", original);

        assertTrue(FaultInjector.inject(file).isEmpty());
        assertEquals(original, Files.readString(file));
    }

    @Test
    void injectsDefaultInterfaceMethod() throws IOException {
        String original = """
                package shop;
                interface Service {
                    int abstractMethod();
                    default int count() {
                        return 1;
                    }
                }
                """;
        Path file = write("Service.java", original);

        try (var fault = FaultInjector.inject(file).orElseThrow()) {
            assertEquals("shop.Service.count", fault.description());
            assertEquals(original.replace("count() {", "count() { " + FAULT),
                    Files.readString(file));
        }
    }

    @Test
    void injectsNestedClassMethodFirstInSourceOrder() throws IOException {
        String original = """
                package shop;
                class Outer {
                    static class Inner {
                        int first() { return 1; }
                    }
                    int later() { return 2; }
                }
                """;
        Path file = write("Outer.java", original);

        try (var fault = FaultInjector.inject(file).orElseThrow()) {
            assertEquals("shop.Outer.Inner.first", fault.description());
            assertEquals(original.replace("first() {", "first() { " + FAULT),
                    Files.readString(file));
        }
    }

    @Test
    void injectsMethodWithEmptyBody() throws IOException {
        String original = "class Service { void run(){} }";
        Path file = write("Service.java", original);

        try (var fault = FaultInjector.inject(file).orElseThrow()) {
            assertEquals("Service.run", fault.description());
            assertEquals("class Service { void run(){ " + FAULT + " } }",
                    Files.readString(file));
        }
    }

    @Test
    void preservesFormattingAndRestoresExactBytes() throws IOException {
        String original = "\uFEFFclass Service {\r\n"
                + "\tint count() {\r\n"
                + "\t\t// café  \r\n"
                + "\t\treturn 42;\r\n"
                + "\t}\r\n"
                + "}";
        byte[] originalBytes = original.getBytes(StandardCharsets.UTF_8);
        Path file = write("Service.java", original);

        try (var fault = FaultInjector.inject(file).orElseThrow()) {
            assertArrayEquals(
                    original.replace("count() {", "count() { " + FAULT)
                            .getBytes(StandardCharsets.UTF_8),
                    Files.readAllBytes(file));
            fault.restore();
            assertArrayEquals(originalBytes, Files.readAllBytes(file));
        }

        assertArrayEquals(originalBytes, Files.readAllBytes(file));
    }

    @Test
    void restoresOnExceptionInCaller() throws IOException {
        String original = "class Service { void run() {} }";
        Path file = write("Service.java", original);

        assertThrows(IllegalStateException.class, () -> {
            try (var fault = FaultInjector.inject(file).orElseThrow()) {
                assertNotEquals(original, Files.readString(file));
                throw new IllegalStateException("benchmark failed");
            }
        });

        assertArrayEquals(original.getBytes(StandardCharsets.UTF_8), Files.readAllBytes(file));
    }

    @Test
    void rejectsInvalidSourceWithoutModifyingIt() throws IOException {
        String original = "class Service { int count() { return ; }";
        Path file = write("Service.java", original);

        assertThrows(ParseProblemException.class, () -> FaultInjector.inject(file));
        assertEquals(original, Files.readString(file));
    }

    @Test
    void injectedNonVoidMethodCompilesAndThrows() throws Exception {
        String original = """
                public class Service {
                    public static int count() {
                        return 42;
                    }
                }
                """;
        Path file = write("Service.java", original);
        Path classes = Files.createDirectory(tempDir.resolve("classes"));

        try (var fault = FaultInjector.inject(file).orElseThrow()) {
            assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                    "-d", classes.toString(), file.toString()));

            try (URLClassLoader loader = new URLClassLoader(
                    new URL[]{classes.toUri().toURL()}, null)) {
                var method = loader.loadClass("Service").getMethod("count");
                InvocationTargetException error = assertThrows(InvocationTargetException.class,
                        () -> method.invoke(null));
                assertInstanceOf(RuntimeException.class, error.getCause());
                assertEquals("changetrail-injected-fault", error.getCause().getMessage());
            }
        }

        assertEquals(original, Files.readString(file));
    }

    private Path write(String name, String contents) throws IOException {
        return Files.writeString(tempDir.resolve(name), contents, StandardCharsets.UTF_8);
    }
}
