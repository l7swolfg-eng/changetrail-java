package dev.changetrail.resolve;

import dev.changetrail.graph.DependencyGraph;
import dev.changetrail.graph.DependencyGraphBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DependencyResolverTest {

    @TempDir
    Path tempDir;

    @Test
    void regexResolverFindsImportedAndSamePackageDependencies() throws IOException {
        Path order = tempDir.resolve("OrderService.java");
        Path payment = tempDir.resolve("PaymentService.java");
        Path logger = tempDir.resolve("Logger.java");
        Path unrelated = tempDir.resolve("Unrelated.java");

        Files.writeString(order, """
                package com.shop.orders;

                import com.shop.payments.PaymentService;

                public class OrderService {
                    private PaymentService payment;
                    private Logger logger;
                    // Unrelated is not a dependency.
                }
                """);

        Map<String, Path> classFiles = Map.of(
                "com.shop.orders.OrderService", order,
                "com.shop.payments.PaymentService", payment,
                "com.shop.orders.Logger", logger,
                "com.shop.orders.Unrelated", unrelated
        );

        Map<String, Map<String, Path>> packageFiles = Map.of(
                "com.shop.orders", Map.of(
                        "OrderService", order,
                        "Logger", logger,
                        "Unrelated", unrelated
                ),
                "com.shop.payments", Map.of("PaymentService", payment)
        );

        ProjectIndex index = new ProjectIndex(classFiles, packageFiles);
        DependencyResolver resolver = new RegexResolver();

        assertEquals(
                Set.of(payment, logger),
                resolver.resolveDependencies(order, index)
        );
    }

    @Test
    void regexResolverRetainsExactImportMatching() throws IOException {
        Path consumer = tempDir.resolve("Consumer.java");
        Path outer = tempDir.resolve("Outer.java");

        Files.writeString(consumer, """
                package com.client;

                import com.x.Outer.Inner;

                public class Consumer {
                    private Inner value;
                }
                """);

        ProjectIndex index = new ProjectIndex(
                Map.of("com.x.Outer", outer),
                Map.of("com.x", Map.of("Outer", outer))
        );

        assertEquals(
                Optional.of(outer),
                index.findByQualifiedName("com.x.Outer.Inner")
        );

        // Prefix lookup is available without changing the regex algorithm.
        DependencyResolver resolver = new RegexResolver();
        assertTrue(resolver.resolveDependencies(consumer, index).isEmpty());
    }

    @Test
    void builderUsesProvidedResolver() throws IOException {
        Path first = tempDir.resolve("First.java");
        Path second = tempDir.resolve("Second.java");

        Files.writeString(first, "public class First {}");
        Files.writeString(second, "public class Second {}");

        DependencyResolver resolver = (file, index) -> {
            assertEquals(Optional.of(first), index.findByQualifiedName("First"));
            assertEquals(Optional.of(second), index.findInPackage("", "Second"));

            return file.equals(second) ? Set.of(first) : Set.of();
        };

        DependencyGraph graph = DependencyGraphBuilder.build(
                tempDir, resolver
        );

        assertEquals(Set.of(second), graph.getAffectedFiles(first));
    }

    @Test
    void projectBuilderUsesProvidedResolver() throws IOException {
        Path mainRoot = Files.createDirectories(
                tempDir.resolve("src/main/java")
        );

        Path testRoot = Files.createDirectories(
                tempDir.resolve("src/test/java")
        );

        Path service = mainRoot.resolve("Service.java");
        Path test = testRoot.resolve("ServiceTest.java");

        Files.writeString(service, "public class Service {}");
        Files.writeString(test, "public class ServiceTest {}");

        DependencyResolver resolver = (file, index) -> {
            assertEquals(Optional.of(service), index.findByQualifiedName("Service"));
            assertEquals(Optional.of(test), index.findByQualifiedName("ServiceTest"));

            return file.equals(test) ? Set.of(service) : Set.of();
        };

        DependencyGraph graph = DependencyGraphBuilder.buildProject(
                tempDir, resolver
        );

        assertEquals(Set.of(test), graph.getAffectedFiles(service));
    }
}
