# ChangeTrail

[![CI](https://github.com/l7swolfg-eng/changetrail-java/actions/workflows/ci.yml/badge.svg)](https://github.com/l7swolfg-eng/changetrail-java/actions/workflows/ci.yml)

**Test impact analysis for Java and Maven projects.** ChangeTrail identifies test classes affected by a code change and generates selections for local development and CI.

## Why

Running an entire test suite for every small change wastes feedback time. ChangeTrail maps source dependencies into a graph and follows the paths affected by a change, so developers can run a focused set of tests. It favors extra tests over missed dependencies and falls back to the full suite when a change cannot be analyzed safely.

## Quick start

Requires Java 21+, Maven 3.9+, and Git for Git-based analysis. From the cloned ChangeTrail repository:

```bash
mvn package
java -jar target/changetrail.jar examples/shop-demo src/main/java/com/shop/payments/PaymentService.java
java -jar target/changetrail.jar . --since main
```

The build produces a self-contained JAR at `target/changetrail.jar`. Replace `main` with an existing Git ref if needed. The shop example identifies `OrderServiceTest.java` through the dependency chain:

```text
PaymentService -> PaymentProcessor -> OrderService -> OrderServiceTest
```

## Architecture

```mermaid
flowchart LR
    ARGS(["Command line"]) -->|"args"| CLI["cli<br/>CliOptionsParser"]
    CLI -->|"CliOptions"| MAIN["Main<br/>wires the pipeline"]
    MAIN -->|"--since ref or file list"| CHG["change<br/>ChangeSource"]
    CHG -->|"ChangeSet"| MAIN
    MAIN -->|"ChangeSet + AnalysisOptions"| ANA["analysis<br/>ImpactAnalyzer"]
    ANA -.->|"filters docs with IgnoreRules"| CHG
    ANA -->|"project root + resolver"| GRF["graph<br/>DependencyGraphBuilder"]
    GRF -->|"each file + ProjectIndex"| RES["resolve<br/>DependencyResolver"]
    RES -->|"files it depends on"| GRF
    GRF -->|"DependencyGraph (BFS)"| ANA
    ANA -->|"AnalysisResult"| MAIN
    MAIN -->|"AnalysisResult"| OUT["output<br/>OutputFormatter"]
    OUT -->|"text, -Dtest=..., or JSON"| STDOUT(["stdout"])
    BEN["bench<br/>Benchmark"] -.->|"reuses"| ANA
```

Arrows show the data passed between packages. Each box is a package, with the class to start reading in. If a non-Java or deleted file changed, `analysis` skips the graph and selects every test.

Each Java file is a graph vertex. If class A depends on B, the graph stores the edge B -> A. Breadth-first search (BFS) finds direct and indirect dependents without looping on cycles. The analyzer combines results for all changed files and includes directly changed tests.

The reusable `ImpactAnalyzer` returns an `AnalysisResult` independently of the CLI, letting the benchmark use the same analysis pipeline.

### Dependency resolution

- **JavaParser (default):** parses Java 21 source into an AST. Looks up qualified names, explicit imports, same-package classes, wildcard imports, and static-import owners against the project index. Handles nested types, generic arguments, inheritance, annotations, casts, and inline qualified references. Ambiguous matches are retained; external types outside the index are ignored.
- **Regex:** uses exact import matching and same-package text references. It is also the per-file fallback when JavaParser cannot parse a source file.

The project uses Java 21, JavaParser Core 3.26.4, Maven, Java NIO, and JUnit 5.

## CLI reference

```bash
java -jar target/changetrail.jar <project-dir> <changed-file>...
java -jar target/changetrail.jar <project-dir> --since <ref>
```

Pass either one or more existing file paths (project-relative or absolute), or `--since`. The two modes are mutually exclusive.

| Option | Default | Purpose |
| --- | --- | --- |
| `--since <ref>` | Explicit file paths | Discover Git changes from the merge base with the ref |
| `--resolver regex\|javaparser` | `javaparser` | Choose the dependency resolver |
| `--format text\|surefire\|json` | `text` | Choose the output format |
| `--no-fallback` | Off | Ignore non-analyzable changes instead of selecting all tests |
| `--ignore "<glob>"` | Default ignore rules | Add a project-relative ignore glob; repeatable |

Git mode uses `git diff --merge-base`, includes committed and uncommitted tracked changes, and excludes untracked files until staged. Paths are relative to the project directory, even when it is inside a larger repository. Renames are treated as deletions and additions.

### Fallback and ignore rules

ChangeTrail selects every Java test-source file under `src/test/java` when a non-ignored change is:

- A non-Java file, including a build file or application resource.
- A Java file outside the conventional Maven source roots.
- A deleted file, including the old path of a rename.

The fallback skips graph construction and reports its reasons. Disable it with `--no-fallback` only when the ignored changes cannot affect tests.

By default, files outside `src/` are ignored if they match `*.md`, `LICENSE*`, `.gitignore`, `.gitattributes`, or are under root-level `docs/`. Source resources still trigger fallback. Extra patterns use Java NIO glob syntax against project-relative paths:

```bash
java -jar target/changetrail.jar . --since main --ignore "*.yml" --ignore "config/**"
```

Ignoring a file removes it from the change seeds, not the dependency graph. Custom patterns can ignore source changes, so use them carefully.

### Output formats

- **Text:** changed files, affected files, affected tests, and fallback reasons.
- **Surefire:** one sorted `-Dtest=ClassA,ClassB` argument with fully qualified class names. No affected tests produces empty output. A run-all fallback lists every test-source class, or `-Dtest=*` if none are found.
- **JSON:** project-relative paths in `changedFiles`, `affectedFiles`, `affectedTests`, and `ignoredFiles`, plus `resolver`, `runAll`, and `fallbackReasons`.

Informational notes go to stderr in machine-readable modes. To run only selected tests in a target project (Bash or Zsh):

```bash
set -o pipefail
java -jar /path/to/changetrail.jar . --since main --format surefire |
  while IFS= read -r selection; do
    mvn -B test "$selection" -Dsurefire.failIfNoSpecifiedTests=false || exit $?
  done
```

The loop skips Maven when selection is empty. The Surefire flag tolerates source files that are not runnable test classes.

## Dogfooding

ChangeTrail can analyze its own source. From the project root, simulate a change to the benchmark's fault injector:

```bash
java -jar target/changetrail.jar . \
  src/main/java/dev/changetrail/bench/FaultInjector.java --format surefire
```

Verified output:

```text
-Dtest=dev.changetrail.bench.BenchmarkSummaryTest,dev.changetrail.bench.BenchmarkTest,dev.changetrail.bench.FaultInjectorTest
```

This selects 3 of the project's 27 test-source files without changing or running the tests. Pass the generated argument to Maven to execute the selection.

## Using in CI

The [CI workflow](.github/workflows/ci.yml) packages and tests ChangeTrail on pushes and pull requests with Temurin JDK 21. It caches Maven dependencies and uploads the executable JAR.

Copy the [impacted-tests example](examples/github-action/impacted-tests.yml) into another Maven project's `.github/workflows/` directory. It checks out ChangeTrail separately, builds it, and analyzes changes against the PR base branch with `--since origin/<base-branch>`. Pin the tool checkout to a trusted commit or release.

Use `fetch-depth: 0` so Git can locate the merge base. The example propagates analysis and Maven failures, and skips the test command on an empty selection. Keep full-suite testing for critical builds.

## Benchmarking

The separate benchmark measures selection efficiency and whether predicted tests catch real failures. It runs one baseline suite, injects a conditional exception into the first concrete method of each sampled production file, runs the full suite again, and compares newly failing test classes with both resolvers' selections. It clears stale Surefire reports before every run and restores the source bytes after each experiment.

Run against a clean, disposable Git checkout of a single-module Maven project:

```bash
java -cp target/changetrail.jar dev.changetrail.bench.Benchmark \
  /path/to/maven-project --max-classes 20 --seed 42 --out /tmp/changetrail-results.csv
```

| Benchmark option | Default | Purpose |
| --- | --- | --- |
| `--test-command "<cmd>"` | `mvn -q -B test` | Full-suite command, run in the target project |
| `--max-classes N` | All production Java files | Limit shuffled candidate files |
| `--seed S` | `42` | Reproducible sample order |
| `--out <path>` | `results.csv` | CSV path relative to the launch directory |

For a Maven wrapper, use `--test-command "./mvnw -q -B test"`. Each test command has a ten-minute timeout and must produce standard XML reports under `target/surefire-reports`.

The benchmark refuses dirty Git trees, untracked or linked production sources, and tracked or linked report directories. Keep the CSV outside the target repository or in an ignored directory. Its parent directory must exist. Do not edit the target during the run. A forced JVM termination can interrupt restoration; use a disposable checkout and run `mvn clean test` afterward to remove mutated compiled artifacts.

### Metrics

The CSV contains one row per injected fault, its declaring class and method, build status, newly failing test classes, and each resolver's selected count, total count, and missed classes. Files with no concrete method are skipped.

| Metric | Definition |
| --- | --- |
| Classes tried | Number of injected faults, including failed builds |
| Faults detected | Compiled experiments with new test failures |
| Average tests selected | Mean percentage of eligible test classes selected across compiled experiments |
| Safety rate | Percentage of detected faults for which no failing class was missed |
| Missed tests | Sum of missed test classes across detected faults |
| Undetected by suite | Compiled experiments without new reported failures |

Counts use the union of baseline and current reported test classes, excluding baseline failures. Failed commands with no reports are marked `compiled=false` and excluded from percentage calculations; this can indicate a build or infrastructure failure, not necessarily a compiler error. Undefined rates are `N/A`. A baseline without reported test classes aborts the benchmark.

## Results

Benchmark on [Apache Commons CLI](https://github.com/apache/commons-cli) (commit `dd32fcc8`), 30 sampled production files, seed 42:

| Project | Resolver | Classes tried | Faults detected | Avg. tests selected | Safety rate | Missed tests |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| Commons CLI | Regex | 26 | 24 | 47.6% | 100% | 0 |
| Commons CLI | JavaParser | 26 | 24 | 47.6% | 100% | 0 |

Four sampled files had no concrete method to mutate, and two injected faults were not caught by any test in the suite. For every fault the suite did catch, ChangeTrail's selection included all failing test classes while running about half the suite. Commons CLI is small and tightly coupled: core types like `Option` and `CommandLine` are used throughout, so many changes reach most tests. Both resolvers agree because the codebase uses only explicit imports and same-package references; the cases where they differ are covered by unit tests.

## Testing

```bash
mvn test
```

JUnit 5 tests cover dependency resolution, transitive and cyclic graph traversal, Git change discovery, CLI parsing, formatting, fallback and ignore behavior, byte-exact fault restoration, Surefire XML parsing, and benchmark statistics. Benchmark orchestration tests use simulated test commands rather than invoking Maven.

## Limitations

- Supports conventional Maven source roots in single-module projects.
- Static project-only name resolution is not a full Java symbol solver; dynamic dependencies and some type references can be missed.
- Test selection identifies potentially affected source files, not guaranteed failing tests. Retain full-suite runs where appropriate.
- One injected exception per file is not exhaustive mutation coverage; benchmark results are specific to the sampled classes and target suite.

## License

MIT.
