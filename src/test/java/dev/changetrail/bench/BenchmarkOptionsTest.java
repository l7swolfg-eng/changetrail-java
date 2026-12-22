package dev.changetrail.bench;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class BenchmarkOptionsTest {

    @Test
    void defaults() {
        BenchmarkOptions options = BenchmarkOptions.parse(new String[]{"project"});
        assertEquals("mvn -q -B test", options.testCommand());
        assertEquals(Integer.MAX_VALUE, options.maxClasses());
        assertEquals(42, options.seed());
        assertEquals(Path.of("results.csv").toAbsolutePath().normalize(), options.output());
    }

    @Test
    void parsesAllOptions() {
        BenchmarkOptions options = BenchmarkOptions.parse(new String[]{"project",
                "--seed", "-7", "--test-command", "./mvnw -B test", "--out", "other.csv",
                "--max-classes", "2"});
        assertEquals(-7, options.seed());
        assertEquals("./mvnw -B test", options.testCommand());
        assertEquals(2, options.maxClasses());
        assertEquals(Path.of("other.csv").toAbsolutePath().normalize(), options.output());
    }

    @Test
    void rejectsInvalidOptions() {
        for (String[] args : new String[][]{
                {}, {"project", "--seed"}, {"project", "--max-classes", "0"},
                {"project", "--max-classes", "bad"}, {"project", "--unknown", "1"},
                {"project", "--seed", "1", "--seed", "2"}
        }) {
            assertThrows(IllegalArgumentException.class, () -> BenchmarkOptions.parse(args));
        }
    }
}
