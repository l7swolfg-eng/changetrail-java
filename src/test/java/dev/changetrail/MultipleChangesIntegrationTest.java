package dev.changetrail;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MultipleChangesIntegrationTest {

    @TempDir
    Path tempDir;

    @Test
    void combinesAffectedTestsWithoutDuplicates() throws IOException {
        Path mainDir = Files.createDirectories(
                tempDir.resolve("src/main/java/com/shop")
        );

        Path testDir = Files.createDirectories(
                tempDir.resolve("src/test/java/com/shop")
        );

        Files.writeString(mainDir.resolve("PaymentService.java"), """
                package com.shop;
                public class PaymentService {}
                """);

        Files.writeString(mainDir.resolve("InventoryService.java"), """
                package com.shop;
                public class InventoryService {}
                """);

        Files.writeString(mainDir.resolve("OrderService.java"), """
                package com.shop;
                public class OrderService {
                    private PaymentService payment;
                    private InventoryService inventory;
                }
                """);

        Files.writeString(testDir.resolve("OrderServiceTest.java"), """
                package com.shop;
                public class OrderServiceTest {
                    private OrderService order;
                }
                """);

        Files.writeString(testDir.resolve("PaymentTest.java"), """
                package com.shop;
                public class PaymentTest {
                    private PaymentService payment;
                }
                """);

        Files.writeString(testDir.resolve("InventoryTest.java"), """
                package com.shop;
                public class InventoryTest {
                    private InventoryService inventory;
                }
                """);

        Files.writeString(testDir.resolve("UnrelatedTest.java"), """
                package com.shop;
                public class UnrelatedTest {}
                """);

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();

        try (PrintStream out = new PrintStream(output, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errors, true, StandardCharsets.UTF_8)) {

            int exitCode = Main.run(new String[]{
                    tempDir.toString(),
                    "src/main/java/com/shop/PaymentService.java",
                    mainDir.resolve("InventoryService.java").toString(),
                    "src/test/java/com/shop/OrderServiceTest.java",
                    "./src/main/java/com/shop/PaymentService.java"
            }, out, err);

            assertEquals(0, exitCode);
        }

        assertEquals("", errors.toString(StandardCharsets.UTF_8));

        List<String> lines = output.toString(StandardCharsets.UTF_8)
                .lines()
                .toList();

        assertEquals(List.of(
                "",
                "ChangeTrail - Test Impact Analysis",
                "",
                "Changed files:",
                "  src/main/java/com/shop/PaymentService.java",
                "  src/main/java/com/shop/InventoryService.java",
                "  src/test/java/com/shop/OrderServiceTest.java",
                "",
                "Affected files:",
                "  src/main/java/com/shop/OrderService.java",
                "  src/test/java/com/shop/InventoryTest.java",
                "  src/test/java/com/shop/PaymentTest.java",
                "",
                "Affected test files:",
                "  src/test/java/com/shop/InventoryTest.java",
                "  src/test/java/com/shop/OrderServiceTest.java",
                "  src/test/java/com/shop/PaymentTest.java",
                "",
                "Total affected tests: 3"
        ), lines);
    }
}
