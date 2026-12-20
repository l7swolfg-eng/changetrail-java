# ChangeTrail

ChangeTrail is a Java command-line tool that analyzes source code dependencies to identify which test files may be affected by a code change.

Instead of rerunning every test in a project, ChangeTrail helps developers identify potentially relevant tests by tracing dependencies between Java classes.

## Features

- Recursively discovers Java source files
- Extracts Java imports and package declarations
- Builds a directed dependency graph
- Uses breadth-first search (BFS) to find affected files
- Supports JavaParser AST-based and regex-based dependency resolution
- Identifies affected test-source files in Maven projects
- Provides a command-line interface for analyzing changes
- Discovers changed Java files using Git
- Supports human-readable, Maven Surefire, and JSON output

## Technologies

- Java 21
- Apache Maven
- JUnit 5
- Java NIO
- JavaParser Core 3.26.4
- Graph algorithms (BFS)

## How It Works

ChangeTrail represents Java files as vertices in a directed graph.

If one class depends on another, the graph stores a reverse dependency edge. This allows the application to determine which files may be affected when a class changes.

For example:

PaymentService → PaymentProcessor → OrderService → OrderServiceTest

If PaymentService changes, ChangeTrail traverses the graph to identify the dependent files and reports OrderServiceTest as a potentially affected test.

### How dependencies are resolved

The default `javaparser` resolver parses Java 21 source into an abstract syntax tree (AST) and collects type references, including generics, inheritance, annotations, object creation, casts, and static qualifiers. It resolves names against the project's own class index without a full symbol solver.

Resolution considers:

1. Fully qualified names, including nested-class prefixes.
2. Single-type imports, which shadow classes with the same simple name in the current package.
3. Classes in the same package.
4. On-demand (wildcard) imports, retaining all plausible matches.
5. Static imports, which add a dependency on their owning class.

External types are ignored when they are not in the project index; java.lang is not analyzed. ChangeTrail prefers false positives to false negatives: an extra selected test is less harmful than missing a broken test.

The `regex` resolver uses exact imports and basic same-package text matching. It is also used as a per-file fallback when JavaParser cannot parse a source file.

## Getting Started

### Requirements

- Java 21 or newer
- Apache Maven 3.9+
- Git with support for `git diff --merge-base` (for `--since` mode)

### Build

Clone the repository and run:

```bash
mvn package
```

This runs the tests and builds an executable JAR at `target/changetrail.jar`, including JavaParser and all runtime dependencies.

### Run

```bash
java -jar target/changetrail.jar \
  <project-directory> <changed-file> [<changed-file>...] [--resolver regex|javaparser] [--format text|surefire|json]
```

Specify one or more changed Java files. Each path can be relative to the specified project directory or absolute. Affected files and tests are combined without duplicates.

Alternatively, discover changed files using Git:

```bash
java -jar target/changetrail.jar \
  <project-directory> --since <ref> [--resolver regex|javaparser] [--format text|surefire|json]
```

The ref can be a branch, tag, or commit. ChangeTrail compares the working tree with the merge base of the ref and HEAD, including committed, staged, and unstaged tracked changes. Untracked files are not included until staged.

Only non-deleted Java files under `src/main/java` or `src/test/java` are analyzed. Other changed files are skipped with a note on standard error. If no Java files changed, ChangeTrail exits successfully. The project directory may be a subfolder of a Git repository.

The `--since` flag cannot be combined with explicit changed-file arguments.

Use `--resolver javaparser` (the default) for AST-based analysis or `--resolver regex` for the original lightweight analysis. The option and its value may appear anywhere after the project directory, including between changed-file arguments.

Use `--format text|surefire|json` to choose an output format (default: `text`). Like `--resolver`, it may appear anywhere after the project directory.

### Example

The repository includes a sample Java project under `examples/shop-demo`.

Run:

```bash
java -jar target/changetrail.jar \
  examples/shop-demo \
  src/main/java/com/shop/payments/PaymentService.java --format text
```

Example output:

```text
ChangeTrail - Test Impact Analysis

Changed file:
  src/main/java/com/shop/payments/PaymentService.java

Affected files:
  src/main/java/com/shop/orders/OrderService.java
  src/main/java/com/shop/payments/PaymentProcessor.java
  src/test/java/com/shop/tests/OrderServiceTest.java

Affected test files:
  src/test/java/com/shop/tests/OrderServiceTest.java

Total affected tests: 1
```

To analyze multiple changed files, run:

```bash
java -jar target/changetrail.jar \
  examples/shop-demo \
  src/main/java/com/shop/payments/PaymentService.java \
  src/main/java/com/shop/payments/PaymentProcessor.java
```

Both changed files are listed, and `OrderServiceTest.java` is reported only once.

To select the regex resolver explicitly, run:

```bash
java -jar target/changetrail.jar \
  examples/shop-demo --resolver regex \
  src/main/java/com/shop/payments/PaymentService.java
```

To discover changes to the example since the branch point with `main`, run:

```bash
java -jar target/changetrail.jar \
  examples/shop-demo --since main
```

Replace `main` with an existing ref in your repository if necessary.

### Other output formats

#### Surefire

```bash
java -jar target/changetrail.jar \
  examples/shop-demo \
  src/main/java/com/shop/payments/PaymentService.java --format surefire
```

Output:

```text
-Dtest=com.shop.tests.OrderServiceTest
```

Surefire mode prints one Maven argument containing sorted, fully qualified test class names derived from paths under `src/test/java`. If no tests are affected, it prints nothing and exits with code 0.

From the root of a target Maven project, use the following Bash or Zsh one-liner to pipe the selection into `mvn test` (replace `/path/to/changetrail.jar` and `main` as needed):

```bash
set -o pipefail; java -jar /path/to/changetrail.jar . --since main --format surefire | while IFS= read -r selection; do mvn test "$selection" -Dsurefire.failIfNoSpecifiedTests=false; done
```

Pass `-Dsurefire.failIfNoSpecifiedTests=false` with the generated selection so Surefire does not fail if none of the specified classes match runnable tests. The loop skips Maven entirely if ChangeTrail prints nothing; running `mvn test` without a `-Dtest` argument would otherwise run the full suite.

#### JSON

```bash
java -jar target/changetrail.jar \
  examples/shop-demo \
  src/main/java/com/shop/payments/PaymentService.java --format json
```

Output:

```json
{
  "changedFiles": ["src/main/java/com/shop/payments/PaymentService.java"],
  "affectedFiles": ["src/main/java/com/shop/orders/OrderService.java", "src/main/java/com/shop/payments/PaymentProcessor.java", "src/test/java/com/shop/tests/OrderServiceTest.java"],
  "affectedTests": ["src/test/java/com/shop/tests/OrderServiceTest.java"],
  "resolver": "javaparser"
}
```

JSON uses project-relative paths with forward slashes and reports the selected resolver. Empty file lists are JSON arrays (`[]`). In both Surefire and JSON modes, informational notes and errors go to standard error, leaving standard output available for automation.

## Testing

The project uses JUnit 5 for unit and integration testing.

Tests cover:

- Java file discovery
- Import and package extraction
- Dependency graph construction
- BFS traversal and circular dependencies
- Test file identification
- End-to-end test impact analysis
- Git-based change discovery and CLI error handling
- CLI option parsing and resolver selection
- Comparison of AST-based and regex-based resolution
- Output formatting, JSON escaping, and machine-readable CLI output

Run all tests using:

```bash
mvn test
```

## Current Limitations

ChangeTrail is a lightweight static analysis tool, not a full Java compiler or test runner.

Current limitations include:

- Only conventional Maven source directories are supported.
- Regex mode uses line-based import parsing and same-package text matching.
- JavaParser mode uses project-only name lookup rather than complete Java semantic resolution and may produce false positives or miss dynamically resolved dependencies.
- Results identify potentially affected test-source files; tests are not executed automatically.

## Future Improvements

- Support additional Maven modules and source roots
- Export dependency graphs for visualization
- Improve test selection accuracy

## License

This project is licensed under the MIT License. See LICENSE for details.
