package dev.changetrail.resolve;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

class JavaTypeLookup {

    private final ProjectIndex index;
    private final String packageName;
    private final Map<String, List<String>> singleImports = new HashMap<>();
    private final List<String> wildcardImports = new ArrayList<>();
    private final Set<Path> importedDependencies = new HashSet<>();

    JavaTypeLookup(CompilationUnit unit, ProjectIndex index) {
        this.index = index;
        this.packageName = unit.getPackageDeclaration()
                .map(declaration -> declaration.getNameAsString())
                .orElse("");

        for (ImportDeclaration declaration : unit.getImports()) {
            registerImport(declaration);
        }
    }

    private void registerImport(ImportDeclaration declaration) {
        String name = declaration.getNameAsString();

        if (declaration.isStatic()) {
            // Both forms of static import depend on the owning class.
            int lastDot = name.lastIndexOf('.');

            if (declaration.isAsterisk()) {
                findQualified(name).ifPresent(importedDependencies::add);
            } else if (lastDot >= 0) {
                findQualified(name.substring(0, lastDot))
                        .ifPresent(importedDependencies::add);
            }
        } else if (declaration.isAsterisk()) {
            wildcardImports.add(name);

            // An on-demand import can also refer to a type's nested classes.
            findQualified(name).ifPresent(importedDependencies::add);
        } else {
            String simpleName = name.substring(name.lastIndexOf('.') + 1);

            // Remember external imports too: they shadow same-package types.
            singleImports.computeIfAbsent(simpleName, key -> new ArrayList<>())
                    .add(name);

            findQualified(name).ifPresent(importedDependencies::add);
        }
    }

    Set<Path> importedDependencies() {
        return Set.copyOf(importedDependencies);
    }

    Set<Path> resolve(String name) {
        if (isJavaLang(name)) {
            return Set.of();
        }

        int firstDot = name.indexOf('.');
        String simpleName = firstDot < 0 ? name : name.substring(0, firstDot);
        String suffix = firstDot < 0 ? "" : name.substring(firstDot);

        // An inline qualified name may identify a project type directly.
        if (firstDot >= 0) {
            Optional<Path> qualified = findQualified(name);

            if (qualified.isPresent()) {
                return Set.of(qualified.get());
            }
        }

        // Single-type imports shadow same-package and on-demand imports.
        List<String> explicit = singleImports.get(simpleName);

        if (explicit != null) {
            Set<Path> matches = new HashSet<>();

            for (String imported : explicit) {
                findQualified(imported + suffix).ifPresent(matches::add);
            }

            return matches;
        }

        Optional<Path> local = index.findInPackage(packageName, simpleName);

        if (local.isPresent() && !isJavaLang(packageName)) {
            return Set.of(local.get());
        }

        // Include every plausible on-demand match when a name is ambiguous.
        // A false positive runs an extra test; a false negative can miss a
        // broken test. Static import owners are already collected above.
        Set<Path> matches = new HashSet<>();

        for (String importedPackage : wildcardImports) {
            findQualified(importedPackage + "." + name).ifPresent(matches::add);
        }

        return matches;
    }

    private Optional<Path> findQualified(String name) {
        if (isJavaLang(name)) {
            return Optional.empty();
        }

        Optional<Path> match = index.findByQualifiedName(name);

        // A type in the default package is not accessible from a named package.
        if (!packageName.isEmpty() && match.isPresent()) {
            int firstDot = name.indexOf('.');
            String first = firstDot < 0 ? name : name.substring(0, firstDot);

            if (match.equals(index.findInPackage("", first))) {
                return Optional.empty();
            }
        }

        return match;
    }

    private boolean isJavaLang(String name) {
        return name.equals("java.lang") || name.startsWith("java.lang.");
    }
}
