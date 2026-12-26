package dev.changetrail.resolve;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseProblemException;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.MethodReferenceExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.type.ClassOrInterfaceType;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Matches references in the Java syntax tree to project files. If parsing fails, it uses {@link
 * RegexResolver} for that file.
 */
public class JavaParserResolver implements DependencyResolver {

    // Use the AST and project index instead of a full symbol solver: external
    // libraries may be unavailable, and project-only lookup is simpler and faster.
    private final JavaParser parser = new JavaParser(
            new ParserConfiguration()
                    .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
    );

    private final DependencyResolver fallback = new RegexResolver();

    /**
     * Configures a Java 21 parser and a regex fallback for files it cannot parse.
     */
    public JavaParserResolver() {
    }

    /**
     * Matches imports and syntax-tree references to the index, using regex if parsing fails.
     *
     * @param file the Java source file to read
     * @param index the class and package index for the project
     * @return the referenced project paths, excluding the source file itself
     * @throws IOException if the source file cannot be read
     */
    @Override
    public Set<Path> resolveDependencies(Path file, ProjectIndex index)
            throws IOException {

        ParseResult<CompilationUnit> result;

        try {
            result = parser.parse(file);
        } catch (ParseProblemException e) {
            return fallback.resolveDependencies(file, index);
        }

        if (!result.isSuccessful() || result.getResult().isEmpty()) {
            return fallback.resolveDependencies(file, index);
        }

        CompilationUnit unit = result.getResult().orElseThrow();
        JavaTypeLookup lookup = new JavaTypeLookup(unit, index);
        Set<Path> dependencies = new HashSet<>(lookup.importedDependencies());

        // Type nodes cover declarations, type arguments, inheritance, new,
        // casts, instanceof, class literals and typed method references.
        for (ClassOrInterfaceType type : unit.findAll(ClassOrInterfaceType.class)) {
            if (!isTypeQualifier(type)) {
                dependencies.addAll(lookup.resolve(type.getNameWithScope()));
            }
        }

        for (AnnotationExpr annotation : unit.findAll(AnnotationExpr.class)) {
            dependencies.addAll(lookup.resolve(annotation.getNameAsString()));
        }

        // Expression qualifiers may refer to a class or an object.
        for (MethodCallExpr call : unit.findAll(MethodCallExpr.class)) {
            call.getScope().ifPresent(scope ->
                    addQualifier(scope, lookup, dependencies));
        }

        for (FieldAccessExpr access : unit.findAll(FieldAccessExpr.class)) {
            addQualifier(access.getScope(), lookup, dependencies);
        }

        for (MethodReferenceExpr reference : unit.findAll(MethodReferenceExpr.class)) {
            addQualifier(reference.getScope(), lookup, dependencies);
        }

        dependencies.remove(file);
        return dependencies;
    }

    private boolean isTypeQualifier(ClassOrInterfaceType type) {
        return type.getParentNode().filter(parent ->
                parent instanceof ClassOrInterfaceType outer
                        && outer.getScope().orElse(null) == type
        ).isPresent();
    }

    private void addQualifier(
            Expression expression,
            JavaTypeLookup lookup,
            Set<Path> dependencies
    ) {
        expressionName(expression).ifPresent(name ->
                dependencies.addAll(lookup.resolve(name)));
    }

    private Optional<String> expressionName(Expression expression) {
        if (expression instanceof NameExpr name) {
            return Optional.of(name.getNameAsString());
        }

        if (expression instanceof FieldAccessExpr access) {
            return expressionName(access.getScope())
                    .map(scope -> scope + "." + access.getNameAsString());
        }

        // Other expressions have their type references visited as AST nodes.
        return Optional.empty();
    }
}
