package com.exteragram.messenger.translator;

import com.exteragram.messenger.translator.core.BaseTranslator;
import com.exteragram.messenger.translator.providers.TelegramTranslator;

public final class TranslatorUtils {
    public static BaseTranslator provider = new TelegramTranslator();
    public static String target = "fr";
    public static BaseTranslator getCurrentTranslator() { return provider; }
    public static String getResolvedTargetLanguageCode() { return target; }
    public static String getDetectedLanguage(org.telegram.messenger.MessageObject message) { return ProductionLanguageCache.getDetectedLanguage(message); }
    public static String primaryLanguageOf(String language) { return language == null ? null : language.split("-")[0]; }
    public static boolean isRestrictedLanguage(String language) { return target.equals(primaryLanguageOf(language)); }
}
