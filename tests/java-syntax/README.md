Run `python tests/java-syntax/run.py` from the repository root with a JDK 17 or newer on `PATH`.
The default list covers the eight Java files changed for inline translation and repeat without attribution, including TranslationScope.java.
Pass explicit Java file paths to check another set.

The tool calls only `JavacTask.parse()` with `--release 17`. It does not resolve Android or application
symbols, run annotation processors, emit class files, or replace a Gradle build. A successful result
confirms Java syntax only; API compatibility, type checking and runtime behavior require separate checks.
