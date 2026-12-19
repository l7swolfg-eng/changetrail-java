# ChangeTrail

ChangeTrail is a Java command-line tool that analyzes source code dependencies to identify which test files may be affected by a code change.

Instead of rerunning every test in a project, ChangeTrail helps developers identify potentially relevant tests by tracing dependencies between Java classes.

## Features

- Recursively discovers Java source files
- Extracts Java imports and package declarations
- Builds a directed dependency graph
- Uses breadth-first search (BFS) to find affected files
- Detects basic same-package class references
- Identifies affected test-source files in Maven projects
- Provides a command-line interface for analyzing changes
- Discovers changed Java files using Git

## Technologies

- Java 21
- Apache Maven
- JUnit 5
- Java NIO
- Graph algorithms (BFS)

## How It Works

ChangeTrail represents Java files as vertices in a directed graph.

If one class depends on another, the graph stores a reverse dependency edge. This allows the application to determine which files may be affected when a class changes.

For example:

PaymentService → PaymentProcessor → OrderService → OrderServiceTest

If PaymentService changes, ChangeTrail traverses the graph to identify the dependent files and reports OrderServiceTest as a potentially affected test.

## Getting Started

### Requirements

- Java 21 or newer
- Apache Maven 3.9+
- Git with support for `git diff --merge-base` (for `--since` mode)

### Build

Clone the repository and run:

```bash
mvn clean test
```

Then compile:

```bash
mvn compile
```

### Run

```bash
java -cp target/classes dev.changetrail.Main \
  <project-directory> <changed-file> [<changed-file>...]
```

Specify one or more changed Java files. Each path can be relative to the specified project directory or absolute. Affected files and tests are combined without duplicates.

Alternatively, discover changed files using Git:

```bash
java -cp target/classes dev.changetrail.Main \
  <project-directory> --since <ref>
```

The ref can be a branch, tag, or commit. ChangeTrail compares the working tree with the merge base of the ref and HEAD, including committed, staged, and unstaged tracked changes. Untracked files are not included until staged.

Only non-deleted Java files under `src/main/java` or `src/test/java` are analyzed. Other changed files are skipped with a note on standard error. If no Java files changed, ChangeTrail exits successfully. The project directory may be a subfolder of a Git repository.

The `--since` flag cannot be combined with explicit changed-file arguments.

### Example

The repository includes a sample Java project under `examples/shop-demo`.

Run:

```bash
java -cp target/classes dev.changetrail.Main \
  examples/shop-demo \
  src/main/java/com/shop/payments/PaymentService.java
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
java -cp target/classes dev.changetrail.Main \
  examples/shop-demo \
  src/main/java/com/shop/payments/PaymentService.java \
  src/main/java/com/shop/payments/PaymentProcessor.java
```

Both changed files are listed, and `OrderServiceTest.java` is reported only once.

To discover changes to the example since the branch point with `main`, run:

```bash
java -cp target/classes dev.changetrail.Main \
  examples/shop-demo --since main
```

Replace `main` with an existing ref in your repository if necessary.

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

Run all tests using:

```bash
mvn test
```

## Current Limitations

ChangeTrail is a lightweight static analysis tool, not a full Java compiler or test runner.

Current limitations include:

- Only conventional Maven source directories are supported.
- Import analysis uses simple line-based parsing.
- Same-package references use text matching, which can produce false positives.
- Some dependencies, including wildcard imports, inheritance, and dynamically resolved references, may be missed.
- Results identify potentially affected test-source files; tests are not executed automatically.

## Future Improvements

- Use JavaParser for more accurate source analysis
- Support additional Maven modules and source roots
- Export dependency graphs for visualization
- Improve test selection accuracy

## License

This project is licensed under the MIT License. See LICENSE for details.
