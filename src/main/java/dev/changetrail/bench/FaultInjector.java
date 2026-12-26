package dev.changetrail.bench;

import com.github.javaparser.JavaParser;
import com.github.javaparser.JavaToken;
import com.github.javaparser.ParseProblemException;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.stmt.Statement;
import com.github.javaparser.printer.lexicalpreservation.LexicalPreservingPrinter;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Optional;

/**
 * Temporarily makes the first method with a body throw an exception for the benchmark.
 */
public class FaultInjector {

    private static final String FAULT =
            "if (true) throw new RuntimeException(\"changetrail-injected-fault\");";

    /**
     * Creates the benchmark utility. Each injection stores its original bytes in a separate
     * handle.
     */
    public FaultInjector() {
    }

    /**
     * Inserts a throw at the start of the first method with a body. Close the returned handle
     * to restore the file.
     *
     * @param file the UTF-8 Java source file to modify
     * @return a restoration handle, or an empty optional if no method has a body
     * @throws IOException if the source cannot be read or written
     * @throws ParseProblemException if JavaParser rejects the source
     */
    public static Optional<InjectedFault> inject(Path file) throws IOException {
        Path sourceFile = file.toAbsolutePath().normalize();
        byte[] original = Files.readAllBytes(sourceFile);
        String source = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(original)).toString();

        JavaParser parser = new JavaParser(new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21));

        ParseResult<CompilationUnit> parsed = parser.parse(source);

        if (!parsed.isSuccessful()) {
            throw new ParseProblemException(parsed.getProblems());
        }

        CompilationUnit unit = parsed.getResult().orElseThrow();
        Optional<MethodDeclaration> firstMethod = unit.findAll(MethodDeclaration.class).stream()
                .filter(method -> method.getBody().isPresent())
                .min(Comparator.comparing(method -> method.getRange().orElseThrow().begin));

        if (firstMethod.isEmpty()) {
            return Optional.empty();
        }

        MethodDeclaration method = firstMethod.get();
        BlockStmt body = method.getBody().orElseThrow();
        String description = describe(sourceFile, method);
        int offset = afterOpeningBrace(source, unit, body);
        LexicalPreservingPrinter.setup(unit);

        // A conditional throw keeps subsequent statements reachable to javac.
        Statement fault = parser.parseStatement(FAULT).getResult().orElseThrow();
        LexicalPreservingPrinter.setup(fault);
        body.addStatement(0, fault);

        // Printing the whole mutated unit can reindent its neighboring statements.
        // Print only the new node and splice it into the untouched original text.
        String insertion = " " + LexicalPreservingPrinter.print(fault);
        if (!Character.isWhitespace(source.charAt(offset))) {
            insertion += " ";
        }
        String mutated = source.substring(0, offset) + insertion + source.substring(offset);

        InjectedFault injected = new InjectedFault(sourceFile, description, original);

        try {
            Files.writeString(sourceFile, mutated, StandardCharsets.UTF_8);
        } catch (IOException e) {
            // A failed write may have truncated the file.
            try {
                injected.restore();
            } catch (IOException restoreError) {
                e.addSuppressed(restoreError);
            }
            throw e;
        }

        return Optional.of(injected);
    }

    private static int afterOpeningBrace(String source, CompilationUnit unit, BlockStmt body) {
        JavaToken brace = body.getTokenRange().orElseThrow().getBegin();
        int offset = 0;

        // Token text includes whitespace, so offsets also work with tabs and CRLF.
        for (JavaToken token : unit.getTokenRange().orElseThrow()) {
            String text = token.getText();
            if (!source.startsWith(text, offset)) {
                break;
            }

            offset += text.length();

            if (token == brace && text.equals("{")) {
                return offset;
            }
        }

        throw new IllegalStateException("Cannot locate method body in original source");
    }

    private static String describe(Path file, MethodDeclaration method) {
        for (Node node = method; node.getParentNode().isPresent();) {
            node = node.getParentNode().orElseThrow();

            if (node instanceof TypeDeclaration<?> type) {
                String owner = type.getFullyQualifiedName().orElse(type.getNameAsString());
                return owner + "." + method.getNameAsString();
            }
        }

        return file.getFileName() + "." + method.getNameAsString();
    }

    /**
     * Identifies the modified method and restores the original source bytes when closed.
     */
    public static final class InjectedFault implements AutoCloseable {
        private final Path file;
        private final String description;
        private final byte[] original;
        private boolean restored;

        private InjectedFault(Path file, String description, byte[] original) {
            this.file = file;
            this.description = description;
            this.original = original;
        }

        /**
         * Identifies the mutation in the benchmark report.
         *
         * @return the declaring type or file and the modified method name
         */
        public String description() {
            return description;
        }

        /**
         * Writes the original bytes back unless the file has already been restored.
         *
         * @throws IOException if the original file cannot be written back
         */
        public void restore() throws IOException {
            if (!restored) {
                // Restore bytes directly, without parsing or re-encoding the source.
                Files.write(file, original);
                restored = true;
            }
        }

        /**
         * Restores the source when a try-with-resources block ends.
         *
         * @throws IOException if the original file cannot be written back
         */
        @Override
        public void close() throws IOException {
            restore();
        }
    }
}
