$ErrorActionPreference = 'Stop'

$repoRoot = Resolve-Path (Join-Path $PSScriptRoot '..\..')
$outputDirectory = Join-Path $env:TEMP 'exteragram-inline-translation-tests'
New-Item -ItemType Directory -Force -Path $outputDirectory | Out-Null

# Compile the production cache methods verbatim, independent of unrelated Android UI APIs.
$translatorUtils = [IO.File]::ReadAllText((Join-Path $repoRoot 'TMessagesProj/src/main/java/com/exteragram/messenger/translator/TranslatorUtils.java'))
$cacheStart = $translatorUtils.IndexOf('    private static final int DETECTED_LANGUAGES_LIMIT')
$cacheEnd = $translatorUtils.IndexOf('    public static void translateWithAlert', $cacheStart)
if ($cacheStart -lt 0 -or $cacheEnd -le $cacheStart) { throw 'Production TranslatorUtils cache section not found' }
$cacheMethods = $translatorUtils.Substring($cacheStart, $cacheEnd - $cacheStart).Replace('@Nullable', '')
$cacheHarness = "package com.exteragram.messenger.translator;
import java.util.LinkedHashMap;
import java.util.Map;
import android.text.TextUtils;
import org.telegram.messenger.*;
public final class ProductionLanguageCache {
" + $cacheMethods + "
private static boolean isRestrictedLanguage(String language) { return TranslatorUtils.isRestrictedLanguage(language); }
}
"
$cacheSource = Join-Path $outputDirectory 'ProductionLanguageCache.java'
[IO.File]::WriteAllText($cacheSource, $cacheHarness, (New-Object Text.UTF8Encoding $false))

# Compile the actual ChatActivity copy helper; Android remeasurement remains a stub boundary.
$chatSource = [IO.File]::ReadAllText((Join-Path $repoRoot 'TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java'))
$copyStart = $chatSource.IndexOf('    private static boolean copyTranslationPayload(')
$copyEnd = $chatSource.IndexOf('    private boolean updateMessageTranslation(', $copyStart)
if ($copyStart -lt 0 -or $copyEnd -le $copyStart) { throw 'Production ChatActivity payload copy method not found' }
$copyMethods = $chatSource.Substring($copyStart, $copyEnd - $copyStart)
$copyHarness = "package com.exteragram.messenger.translator;
import android.text.TextUtils;
import org.telegram.messenger.MessageObject;
public final class ProductionTranslationPayloadCopy {
" + $copyMethods + "
public static boolean run(MessageObject source, MessageObject target, boolean force) { return copyTranslationPayload(source, target, force); }
}
"
$copySource = Join-Path $outputDirectory 'ProductionTranslationPayloadCopy.java'
[IO.File]::WriteAllText($copySource, $copyHarness, (New-Object Text.UTF8Encoding $false))

$stubs = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'stubs') -Recurse -Filter '*.java' | ForEach-Object { $_.FullName })
$sources = @(
    (Join-Path $repoRoot 'TMessagesProj/src/main/java/com/exteragram/messenger/translator/InlineTranslationController.java'),
    (Join-Path $repoRoot 'TMessagesProj/src/main/java/com/exteragram/messenger/translator/InlineTranslationState.java'),
    (Join-Path $PSScriptRoot 'InlineTranslationControllerTest.java'),
    (Join-Path $PSScriptRoot 'InlineTranslationStateTest.java'),
    (Join-Path $PSScriptRoot 'TranslatorLanguageCacheTest.java'),
    (Join-Path $PSScriptRoot 'TranslationPayloadCopyTest.java'),
    $cacheSource,
    $copySource
)

javac --release 17 -encoding UTF-8 -d $outputDirectory @stubs @sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

java -cp $outputDirectory com.exteragram.messenger.translator.InlineTranslationControllerTest
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

java -cp $outputDirectory com.exteragram.messenger.translator.InlineTranslationStateTest
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

java -cp $outputDirectory com.exteragram.messenger.translator.TranslatorLanguageCacheTest
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

java -cp $outputDirectory com.exteragram.messenger.translator.TranslationPayloadCopyTest
exit $LASTEXITCODE
