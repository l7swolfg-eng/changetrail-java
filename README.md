# ChangeTrail

[![CI](https://github.com/l7swolfg-eng/changetrail-java/actions/workflows/ci.yml/badge.svg)](https://github.com/l7swolfg-eng/changetrail-java/actions/workflows/ci.yml)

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
- Falls back to all tests for changes that cannot be safely analyzed
- Ignores documentation changes by default and supports custom ignore globs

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
  <project-directory> <changed-file> [<changed-file>...] [--resolver regex|javaparser] [--format text|surefire|json] [--no-fallback] [--ignore <glob>]...
```

Specify one or more changed files. Each path can be relative to the specified project directory or absolute; a missing file or directory argument is an error. Affected files and tests are combined without duplicates.

Alternatively, discover changed files using Git:

```bash
java -jar target/changetrail.jar \
  <project-directory> --since <ref> [--resolver regex|javaparser] [--format text|surefire|json] [--no-fallback] [--ignore <glob>]...
```

The ref can be a branch, tag, or commit. ChangeTrail compares the working tree with the merge base of the ref and HEAD, including committed, staged, and unstaged tracked changes. Untracked files are not included until staged.

Git changes are categorized into existing analyzable Java files, other files, and deleted files. The project directory may be a subfolder of a Git repository. Renames are treated as a deletion and an addition so the removed path cannot be missed.

The `--since` flag cannot be combined with explicit changed-file arguments.

Use `--resolver javaparser` (the default) for AST-based analysis or `--resolver regex` for the original lightweight analysis. The option and its value may appear anywhere after the project directory, including between changed-file arguments.

Use `--format text|surefire|json` to choose an output format (default: `text`). Like `--resolver`, it may appear anywhere after the project directory.

### Safe fallback

By default, ChangeTrail selects all existing Java test-source files under `src/test/java` if any non-ignored change cannot be analyzed by its Java dependency graph:

- Non-Java files such as `pom.xml`, configuration, or resources.
- Java files outside `src/main/java` and `src/test/java`.
- Deleted files detected by Git, including the old paths of renamed files.

Any of these changes could affect tests without a visible Java dependency edge. The fallback skips graph construction, reports all non-ignored changed paths (including deleted paths), and selects all test-source files. The affected-file list contains selected tests that were not changed directly, rather than inferred production dependencies. Text output includes a `Running all tests` line with the reasons. JSON includes `runAll` and `fallbackReasons`, and Surefire reports fallback reasons on standard error.

For example, from the ChangeTrail project root:

```bash
java -jar target/changetrail.jar . pom.xml --format text
```

Use `--no-fallback` to ignore other and deleted files and analyze only the existing Java files under the source roots. Each ignored change produces a note on standard error. This can miss impacted tests and should only be used when you are confident that the ignored changes do not affect them.

```bash
java -jar target/changetrail.jar . pom.xml \
  src/main/java/dev/changetrail/Main.java --no-fallback
```

The flag may appear anywhere after the project directory and works with both explicit paths and `--since`. Missing explicit files are still errors, even with `--no-fallback`; use Git mode to detect deletions.

### Ignored files

Before dependency analysis or fallback selection, ChangeTrail ignores these paths by default:

- Files outside the project's `src/` directory whose filenames match `*.md` or `LICENSE*`, or are exactly `.gitignore` or `.gitattributes`.
- Any file under the project's root `docs/` directory.

These rules also apply to deleted files. No file under `src/` is ignored by default, even Markdown or license files in `src/main/resources/`. A README-only change therefore selects no tests, while a README plus a `pom.xml` change still selects every test.

Add extra rules with the repeatable `--ignore <glob>` option. Patterns use Java NIO glob syntax and match the entire path relative to the project root, using forward slashes for directory separators. Quote globs in your shell: `*.yml` matches root-level YAML files, while `config/**` matches files below `config/`.

```bash
java -jar target/changetrail.jar . --since main \
  --ignore "*.yml" --ignore "config/**" --format json
```

Custom patterns can explicitly ignore files under `src/`, including Java change seeds. Use them carefully: ignoring a meaningful change may cause missed tests. An ignored change does not remove that file from the dependency graph or from a full-test selection. Explicit paths must still exist.

Every ignored change is reported on standard error and in the JSON `ignoredFiles` array. The array includes files skipped by `--no-fallback` as well. Ignored paths are omitted from `changedFiles` and `fallbackReasons`, and a documentation-only change produces empty Surefire output.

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

Surefire mode prints one Maven argument containing sorted, fully qualified test class names derived from paths under `src/test/java`. If no tests are affected during normal analysis, it prints nothing and exits with code 0. During fallback, it lists every discovered test class explicitly; if no test-source files exist, it prints `-Dtest=*` to ensure the caller does not skip Maven.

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
  "resolver": "javaparser",
  "runAll": false,
  "fallbackReasons": [],
  "ignoredFiles": []
}
```

JSON uses project-relative paths with forward slashes and reports the selected resolver. Empty file lists are JSON arrays (`[]`). The `runAll` flag indicates a safety fallback and `fallbackReasons` explains why it was triggered. When fallback is disabled or unnecessary, these fields are `false` and `[]`. In both Surefire and JSON modes, informational notes and errors go to standard error, leaving standard output available for automation.

## Using in CI

ChangeTrail's [CI workflow](.github/workflows/ci.yml) runs on pushes and pull requests. It builds and tests the project with Temurin JDK 21, caches Maven dependencies, and uploads `target/changetrail.jar` as a build artifact.

To use ChangeTrail in another single-module Maven project, copy the [example impacted-tests workflow](examples/github-action/impacted-tests.yml) to `.github/workflows/impacted-tests.yml` in that project's repository. The example checks out ChangeTrail separately from `l7swolfg-eng/changetrail-java` and packages its executable JAR. For reproducibility, pin that checkout to a trusted release tag or commit SHA containing the features used by the example.

The target project is checked out with `fetch-depth: 0`. GitHub Actions normally uses a shallow checkout, which may omit the commits and remote branch reference needed to determine the merge base. Fetching the full history lets ChangeTrail compare the pull request's working tree with the common ancestor of its base branch.

The example passes the PR base branch (GitHub's `github.base_ref`) to `--since origin/<base-branch>` and requests Surefire output. It runs `mvn -B test "$selection" -Dsurefire.failIfNoSpecifiedTests=false` when ChangeTrail returns a non-empty selection, and logs "No affected tests" when the successful analysis returns nothing. A failed ChangeTrail analysis or Maven command fails the workflow rather than silently skipping tests.

The safety fallback stays enabled, so non-ignored configuration changes or deleted files select all tests. Static analysis is not a guarantee that every failure is detected; retain full-suite testing where appropriate.

## Benchmarking

The benchmark measures how well each resolver selects tests that actually fail after a controlled source mutation. It uses the existing ImpactAnalyzer and FaultInjector, not CLI-output parsing.

Build ChangeTrail, then run the benchmark against a **clean Git checkout of a single-module Maven project** using Java 21 or newer and Surefire XML reports in `target/surefire-reports`:

```bash
mvn package
java -cp target/changetrail.jar dev.changetrail.bench.Benchmark \
  /path/to/maven-project --max-classes 20 --seed 42 --out /tmp/changetrail-results.csv
```

Options:

| Option | Default | Meaning |
| --- | --- | --- |
| `--test-command "<cmd>"` | `mvn -q -B test` | Full-suite command, executed through the platform shell from the target project root |
| `--max-classes N` | All production Java files | Limit the number of candidate files after shuffling; files with no concrete method are skipped |
| `--seed S` | `42` | Seed for a reproducible candidate order |
| `--out <path>` | `results.csv` | CSV output path, relative to the directory where the benchmark is launched |

For a project with a Maven wrapper, for example:

```bash
java -cp target/changetrail.jar dev.changetrail.bench.Benchmark \
  /path/to/maven-project --test-command "./mvnw -q -B test" --out /tmp/wrapper-results.csv
```

The benchmark refuses dirty Git working trees (including untracked files), untracked or linked production sources, and tracked or linked Surefire report directories. **Use a disposable checkout**, do not edit it during the benchmark, and keep the CSV outside the target repository or in an ignored directory. The output directory must exist. Only run trusted test commands; each command has a ten-minute timeout.

1. Run the baseline suite and record its reported test classes and failures. A baseline with no reported test classes stops the experiment; pre-existing failing classes are excluded from subsequent metrics.
2. Shuffle the sorted production Java files with the chosen seed. For each candidate with a concrete method, insert a conditional throw at the beginning of its first method.
3. Delete the previous Surefire reports before every suite run, including the baseline. Read new failure/error reports and run impact analysis for the changed file with both resolvers.
4. Restore the source byte for byte when each experiment exits, including on exceptions, then write one CSV row per injected fault and print the summary.

The CSV records the declaring class, method, `compiled`, newly failing test classes, and each resolver's selected count, total count, and missed classes. Class sets are sorted and separated by semicolons within CSV cells. `compiled=false` is a proxy for an unusable experiment: the test command exited unsuccessfully and produced no XML reports. It may indicate a compilation error or another build/test infrastructure failure rather than a proven compiler failure.

The test-class denominator is the union of classes reported by the baseline and the current run, minus baseline-failing classes. Selection counts only matching reported test classes, not helper Java files; selecting an outer test file also counts its reported nested test classes.

| Summary metric | Definition |
| --- | --- |
| Classes tried | Number of files where a fault was injected, including unsuccessful builds |
| Faults detected | Compiled experiments with at least one newly failing test class |
| Average % selected | Mean of selected / total for compiled experiments with nonzero eligible test counts |
| Safety rate | Percentage of detected faults for which the resolver missed no newly failing test class |
| Total missed tests | Sum of missed test classes across detected faults (a class may count in multiple experiments) |
| Undetected by suite | Compiled experiments where no new failing test class was reported |

Undefined percentages are shown as `N/A`; failed builds without reports are counted separately, not as undetected faults. A successful command without reports is noted and has no observed failures. A single injected exception per file is not exhaustive mutation coverage. Results depend on the target suite, should be interpreted alongside baseline failures, and do not prove general soundness. Source files are restored in normal execution and exception paths, but forcibly killing the JVM can lose the in-memory backup. Run `mvn clean test` in the target project after the benchmark to remove potentially mutated compiled artifacts and regenerate fresh reports.

## Results

*Placeholder — add measurements from real benchmark runs here.*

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
- Safe fallback for non-Java changes, deletions, and changes outside source roots
- Default documentation ignores, repeatable glob patterns, and ignored-file reporting
- Reversible fault injection, Surefire report parsing, benchmark metrics, and benchmark orchestration using fake test commands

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
- Normal impact analysis identifies potentially affected test-source files; the separate benchmark runs the full test suite explicitly.

## Future Improvements

- Support additional Maven modules and source roots
- Export dependency graphs for visualization
- Improve test selection accuracy

## License

This project is licensed under the MIT License. See LICENSE for details.
