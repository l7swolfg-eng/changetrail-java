package dev.changetrail;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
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

        DependencyResolver resolver = new RegexResolver();

        assertEquals(
                Set.of(payment, logger),
                resolver.resolveDependencies(order, classFiles, packageFiles)
        );
    }

    @Test
    void builderUsesProvidedResolver() throws IOException {
        Path first = tempDir.resolve("First.java");
        Path second = tempDir.resolve("Second.java");

        Files.writeString(first, "public class First {}");
        Files.writeString(second, "public class Second {}");

        DependencyResolver resolver = (file, classFiles, packageFiles) -> {
            assertEquals(first, classFiles.get("First"));
            assertEquals(second, packageFiles.get("").get("Second"));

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

        DependencyResolver resolver = (file, classFiles, packageFiles) -> {
            assertEquals(service, classFiles.get("Service"));
            assertEquals(test, classFiles.get("ServiceTest"));

            return file.equals(test) ? Set.of(service) : Set.of();
        };

        DependencyGraph graph = DependencyGraphBuilder.buildProject(
                tempDir, resolver
        );

        assertEquals(Set.of(test), graph.getAffectedFiles(service));
    }
}
