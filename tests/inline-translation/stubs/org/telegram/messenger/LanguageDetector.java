package org.telegram.messenger;

public final class LanguageDetector {
    public interface Success { void run(String language); }
    public interface Failure { void run(Exception error); }
    public static boolean hasSupport() { return true; }
    public static String next = "en", lastText;
    public static boolean defer;
    public static final java.util.ArrayList<Success> successes = new java.util.ArrayList<>();
    public static final java.util.ArrayList<Failure> failures = new java.util.ArrayList<>();
    public static void detectLanguage(String text, Success success, Failure failure) { lastText = text; if (defer) { successes.add(success); failures.add(failure); } else success.run(next); }
    public static void reset() { defer = false; next = "en"; lastText = null; successes.clear(); failures.clear(); }
}
