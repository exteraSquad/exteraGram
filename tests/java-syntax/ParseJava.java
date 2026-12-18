import com.sun.source.util.JavacTask;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Parse only: deliberately does not analyze or resolve Android/application symbols. */
public final class ParseJava {
    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            throw new IllegalArgumentException("Supply one or more Java source files");
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("Run with a JDK 17 or newer, not a JRE");
        }
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(
                diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
            JavacTask task = (JavacTask) compiler.getTask(null, files, diagnostics,
                    List.of("--release", "17", "-proc:none"), null,
                    files.getJavaFileObjectsFromStrings(Arrays.asList(args)));
            int count = 0;
            for (var ignored : task.parse()) {
                ++count;
            }
            long errors = diagnostics.getDiagnostics().stream()
                    .filter(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR).count();
            for (var diagnostic : diagnostics.getDiagnostics()) {
                System.err.println(diagnostic);
            }
            System.out.println("Java 17 syntax parse: " + count + " files; errors=" + errors);
            System.out.println("Android symbols were not resolved. This is not an application build.");
            if (errors > 0) {
                System.exit(1);
            }
        }
    }
}
