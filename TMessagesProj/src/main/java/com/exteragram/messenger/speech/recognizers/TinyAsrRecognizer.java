/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.speech.recognizers;

import android.text.TextUtils;

import com.exteragram.messenger.speech.VoiceRecognitionController;
import com.exteragram.messenger.speech.utils.FormatConverter;
import com.exteragram.messenger.utils.network.ExteraHttpClient;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class TinyAsrRecognizer implements VoiceRecognitionController.RecognitionProvider, AutoCloseable {
    private static final String HF_BASE_URL = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/";
    private static final String GH_BASE_URL = "https://raw.githubusercontent.com/dkaraush/tinyasr/main/models/";

    private static final String VAD_FILE = "silero_vad.onnx";
    private static final long VAD_GZ_SIZE = 1936861L;

    private static final String PARA_FILE = "tinypar.tpar";
    private static final long PARA_GZ_SIZE = 714826L;

    private static final class ModelSpec {
        final String language;
        final String packFile;
        final String modelCode;
        final VoiceRecognitionController.RecognitionModel model;

        ModelSpec(String language, String packFile, String modelCode, long compressedSize) {
            this.language = language;
            this.packFile = packFile;
            this.modelCode = modelCode;
            this.model = new VoiceRecognitionController.RecognitionModel(
                    language,
                    HF_BASE_URL + packFile + ".gz",
                    compressedSize
            );
        }
    }

    private final OkHttpClient client = ExteraHttpClient.INSTANCE.getClient()
            .newBuilder()
            .readTimeout(30, TimeUnit.SECONDS)
            .build();

    private final File modelsDir = resolveModelsDir();
    private final Object downloadLock = new Object();
    private final Object modelLoadLock = new Object();
    private final Map<String, Long> loadedModels = new ConcurrentHashMap<>();

    private final List<ModelSpec> specs = new ArrayList<>() {{
        addSpec("en", "en-ru-uk.tzf", 33400935L);
        addSpec("es", "en-es-it-pt.tzf", 32201841L);
        addSpec("zh", "zh.tzf", 37248428L);
        addSpec("hi", "hi-mr-ur.tzf", 31845582L);
        addSpec("fa", "fa.tzf", 35815690L);
        addSpec("fr", "fr-de.tzf", 32274593L);
        addSpec("ru", "en-ru-uk.tzf", 33400935L);
        addSpec("pt", "en-es-it-pt.tzf", 32201841L);
        addSpec("de", "fr-de.tzf", 32274593L);
        addSpec("ja", "ja.tzf", 38764152L);
        addSpec("ko", "ko.tzf", 37771646L);
        addSpec("it", "en-es-it-pt.tzf", 32201841L);
        addSpec("uk", "en-ru-uk.tzf", 33400935L);
        addSpec("gu", "gu-bn-pa-si-or-as.tzf", 38290793L);
        addSpec("pl", "pl-cs-sk.tzf", 31813763L);
        addSpec("nl", "nl-sv-no-da-is-af.tzf", 38278216L);
        addSpec("tr", "tr-az.tzf", 31313496L);
        addSpec("vi", "vi.tzf", 36794068L);
        addSpec("cs", "pl-cs-sk.tzf", 31813763L);
        addSpec("uz", "uz.tzf", 34192838L);
        addSpec("kk", "kk-ky.tzf", 37766858L);
        addSpec("tg", "tg.tzf", 36742394L);

        addSpec("af", "nl-sv-no-da-is-af.tzf", 38278216L);
        addSpec("am", "am.tzf", 36730123L);
        addSpec("ar", "ar.tzf", 31288180L);
        addSpec("as", "gu-bn-pa-si-or-as.tzf", 38290793L);
        addSpec("az", "tr-az.tzf", 31313496L);
        addSpec("ba", "tt-ba.tzf", 37754681L);
        addSpec("be", "be.tzf", 36771925L);
        addSpec("bg", "bg-sr-hr-bs-sl-mk.tzf", 36792910L);
        addSpec("bn", "bn.tzf", 35834382L);
        addSpec("bs", "bg-sr-hr-bs-sl-mk.tzf", 36792910L);
        addSpec("da", "nl-sv-no-da-is-af.tzf", 38278216L);
        addSpec("el", "el.tzf", 35845004L);
        addSpec("et", "hu-fi-et.tzf", 37774766L);
        addSpec("fi", "hu-fi-et.tzf", 37774766L);
        addSpec("he", "he.tzf", 37799563L);
        addSpec("hr", "bg-sr-hr-bs-sl-mk.tzf", 36792910L);
        addSpec("hu", "hu-fi-et.tzf", 37774766L);
        addSpec("hy", "ka-hy.tzf", 36813389L);
        addSpec("id", "id-ms.tzf", 31307736L);
        addSpec("is", "nl-sv-no-da-is-af.tzf", 38278216L);
        addSpec("ka", "ka-hy.tzf", 36813389L);
        addSpec("km", "en-km.tzf", 30127841L);
        addSpec("kn", "ta-te-kn-ml.tzf", 38749394L);
        addSpec("ku", "ku.tzf", 36787158L);
        addSpec("ky", "kk-ky.tzf", 37766858L);
        addSpec("lo", "th-lo.tzf", 36804870L);
        addSpec("lt", "lt-lv.tzf", 36807639L);
        addSpec("lv", "lt-lv.tzf", 36807639L);
        addSpec("mk", "bg-sr-hr-bs-sl-mk.tzf", 36792910L);
        addSpec("ml", "ta-te-kn-ml.tzf", 38749394L);
        addSpec("mn", "mn.tzf", 36715471L);
        addSpec("mr", "hi-mr-ur.tzf", 31845582L);
        addSpec("ms", "id-ms.tzf", 31307736L);
        addSpec("my", "my.tzf", 35838550L);
        addSpec("no", "nl-sv-no-da-is-af.tzf", 38278216L);
        addSpec("or", "gu-bn-pa-si-or-as.tzf", 38290793L);
        addSpec("pa", "gu-bn-pa-si-or-as.tzf", 38290793L);
        addSpec("ro", "ro-sq.tzf", 36809390L);
        addSpec("si", "gu-bn-pa-si-or-as.tzf", 38290793L);
        addSpec("sk", "pl-cs-sk.tzf", 31813763L);
        addSpec("sl", "bg-sr-hr-bs-sl-mk.tzf", 36792910L);
        addSpec("sq", "ro-sq.tzf", 36809390L);
        addSpec("sr", "bg-sr-hr-bs-sl-mk.tzf", 36792910L);
        addSpec("sv", "nl-sv-no-da-is-af.tzf", 38278216L);
        addSpec("ta", "ta-te-kn-ml.tzf", 38749394L);
        addSpec("te", "ta-te-kn-ml.tzf", 38749394L);
        addSpec("th", "th-lo.tzf", 36804870L);
        addSpec("tk", "tk.tzf", 36778359L);
        addSpec("tt", "tt-ba.tzf", 37754681L);
        addSpec("ur", "hi-mr-ur.tzf", 31845582L);
        addSpec("yue", "yue.tzf", 39728127L);
    }

        private void addSpec(String language, String packFile, long compressedSize) {
            add(new ModelSpec(language, packFile, language, compressedSize));
        }
    };

    private final Map<String, ModelSpec> specByLanguage = new HashMap<>();
    private final List<VoiceRecognitionController.RecognitionModel> availableModels;

    public TinyAsrRecognizer() {
        List<VoiceRecognitionController.RecognitionModel> list = new ArrayList<>(specs.size());
        for (ModelSpec spec : specs) {
            specByLanguage.put(spec.language, spec);
            list.add(spec.model);
        }
        this.availableModels = Collections.unmodifiableList(list);
    }

    private static File resolveModelsDir() {
        File baseDir = ApplicationLoader.applicationContext.getExternalFilesDir(null);
        if (baseDir == null) {
            baseDir = ApplicationLoader.applicationContext.getFilesDir();
        }
        return new File(baseDir, "TinyASR Models");
    }

    @Override
    public List<VoiceRecognitionController.RecognitionModel> listAvailableModels() {
        return availableModels;
    }

    @Override
    public List<VoiceRecognitionController.RecognitionModel> listDownloadedModels() {
        File vadFile = new File(modelsDir, VAD_FILE);
        if (!vadFile.exists() || vadFile.length() == 0) {
            return Collections.emptyList();
        }
        List<VoiceRecognitionController.RecognitionModel> downloaded = new ArrayList<>();
        for (ModelSpec spec : specs) {
            File pack = new File(modelsDir, spec.packFile);
            if (pack.exists() && pack.length() > 0) {
                downloaded.add(spec.model);
            }
        }
        return downloaded;
    }

    @Override
    public void downloadModel(String modelName, VoiceRecognitionController.DownloadModelCallback callback) {
        ModelSpec spec = specByLanguage.get(modelName);
        if (spec == null) {
            callback.onError(new IllegalArgumentException("Model not found: " + modelName));
            return;
        }

        synchronized (downloadLock) {
            try {
                if (!modelsDir.exists() && !modelsDir.mkdirs()) {
                    throw new IOException("Failed to create models directory: " + modelsDir.getAbsolutePath());
                }

                File vadFile = new File(modelsDir, VAD_FILE);
                File paraFile = new File(modelsDir, PARA_FILE);
                File packFile = new File(modelsDir, spec.packFile);

                boolean needVad = !vadFile.exists() || vadFile.length() == 0;
                boolean needPara = !paraFile.exists() || paraFile.length() == 0;
                boolean needPack = !packFile.exists() || packFile.length() == 0;

                long totalBytes = (needVad ? VAD_GZ_SIZE : 0L)
                        + (needPara ? PARA_GZ_SIZE : 0L)
                        + (needPack ? spec.model.getSize() : 0L);
                long[] downloadedOffset = new long[]{0L};

                if (needVad) {
                    downloadAndUnpackGzip(VAD_FILE + ".gz", vadFile, VAD_GZ_SIZE, downloadedOffset, totalBytes, callback);
                }

                if (needPara) {
                    try {
                        downloadAndUnpackGzip(PARA_FILE + ".gz", paraFile, PARA_GZ_SIZE, downloadedOffset, totalBytes, callback);
                    } catch (Exception e) {
                        FileLog.e("Optional tinypar download failed", e);
                        downloadedOffset[0] += PARA_GZ_SIZE;
                    }
                }

                if (needPack) {
                    downloadAndUnpackGzip(spec.packFile + ".gz", packFile, spec.model.getSize(), downloadedOffset, totalBytes, callback);
                }

                callback.onCompleted();
            } catch (Exception e) {
                FileLog.e("Failed to download TinyASR model", e);
                callback.onError(e);
            }
        }
    }

    private void downloadAndUnpackGzip(
            String remoteFileName,
            File targetFile,
            long expectedSize,
            long[] downloadedOffset,
            long totalBytes,
            VoiceRecognitionController.DownloadModelCallback callback
    ) throws IOException {
        File gzTmp = new File(modelsDir, targetFile.getName() + ".gz.tmp");
        File outTmp = new File(modelsDir, targetFile.getName() + ".tmp");

        try {
            downloadFileWithFallback(remoteFileName, gzTmp, expectedSize, downloadedOffset[0], totalBytes, callback);
            downloadedOffset[0] += expectedSize;

            if (downloadedOffset[0] >= totalBytes) {
                callback.onProgress(1.0f);
            }

            gunzipFile(gzTmp, outTmp);

            if (targetFile.exists() && !targetFile.delete()) {
                throw new IOException("Failed to replace existing file: " + targetFile.getAbsolutePath());
            }
            if (!outTmp.renameTo(targetFile)) {
                throw new IOException("Failed to rename unpacked model to " + targetFile.getAbsolutePath());
            }
        } finally {
            deleteQuietly(gzTmp);
            deleteQuietly(outTmp);
        }
    }

    private void downloadFileWithFallback(
            String remoteFileName,
            File destination,
            long expectedSize,
            long offsetBytes,
            long totalBytes,
            VoiceRecognitionController.DownloadModelCallback callback
    ) throws IOException {
        IOException lastError = null;
        String[] urls = {HF_BASE_URL + remoteFileName, GH_BASE_URL + remoteFileName};
        for (String url : urls) {
            try {
                downloadSingleFile(url, destination, expectedSize, offsetBytes, totalBytes, callback);
                return;
            } catch (IOException e) {
                lastError = e;
                FileLog.e("Download failed from " + url, e);
                deleteQuietly(destination);
            }
        }
        throw lastError != null ? lastError : new IOException("Failed to download " + remoteFileName);
    }

    private void downloadSingleFile(
            String url,
            File destination,
            long expectedSize,
            long offsetBytes,
            long totalBytes,
            VoiceRecognitionController.DownloadModelCallback callback
    ) throws IOException {
        Request request = new Request.Builder().url(url).build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("HTTP " + response.code() + " for " + url);
            }
            ResponseBody body = response.body();
            if (body == null) {
                throw new IOException("Empty response body for " + url);
            }

            long contentLen = body.contentLength();
            long fileTotal = contentLen > 0 ? contentLen : expectedSize;
            long denom = Math.max(1L, totalBytes > 0 ? totalBytes : fileTotal);

            try (InputStream in = body.byteStream();
                 OutputStream out = new BufferedOutputStream(new FileOutputStream(destination))) {
                byte[] buffer = new byte[8192];
                long fileBytes = 0;
                int bytesRead;
                while ((bytesRead = in.read(buffer)) != -1) {
                    out.write(buffer, 0, bytesRead);
                    fileBytes += bytesRead;
                    float progress = (float) (offsetBytes + fileBytes) / (float) denom;
                    callback.onProgress(Math.min(0.99f, Math.max(0.0f, progress)));
                }
            }
        }
    }

    private static void gunzipFile(File srcGz, File dstFile) throws IOException {
        try (InputStream in = new GZIPInputStream(new BufferedInputStream(new FileInputStream(srcGz)), 16384);
             OutputStream out = new BufferedOutputStream(new FileOutputStream(dstFile), 16384)) {
            byte[] buffer = new byte[16384];
            int len;
            while ((len = in.read(buffer)) != -1) {
                out.write(buffer, 0, len);
            }
        }
    }

    private static void deleteQuietly(File file) {
        if (file != null && file.exists() && !file.delete()) {
            FileLog.e("Failed to delete temporary file: " + file.getAbsolutePath());
        }
    }

    @Override
    public void deleteModel(String modelName) throws Exception {
        ModelSpec spec = specByLanguage.get(modelName);
        if (spec == null) {
            throw new IllegalArgumentException("Model not found: " + modelName);
        }

        synchronized (modelLoadLock) {
            Long ptr = loadedModels.remove(spec.packFile);
            if (ptr != null && ptr != 0L) {
                NativeTinyAsr.freeModel(ptr);
            }
        }

        File packFile = new File(modelsDir, spec.packFile);
        if (!packFile.exists()) {
            throw new IllegalStateException("Model is not downloaded: " + modelName);
        }
        if (!packFile.delete()) {
            throw new IOException("Failed to delete model file: " + packFile.getAbsolutePath());
        }

        boolean anyPackLeft = false;
        File[] files = modelsDir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && f.getName().endsWith(".tzf")) {
                    anyPackLeft = true;
                    break;
                }
            }
        }
        if (!anyPackLeft) {
            deleteQuietly(new File(modelsDir, VAD_FILE));
            deleteQuietly(new File(modelsDir, PARA_FILE));
        }
    }

    @Override
    public void recognize(String filePath, String language, VoiceRecognitionController.RecognitionCallback callback) {
        ModelSpec spec = specByLanguage.get(language);
        if (spec == null) {
            callback.onLanguageNotSupported(language);
            return;
        }

        File packFile = new File(modelsDir, spec.packFile);
        File vadFile = new File(modelsDir, VAD_FILE);
        if (!packFile.exists() || packFile.length() == 0 || !vadFile.exists() || vadFile.length() == 0) {
            callback.onLanguageNotDownloaded(language);
            return;
        }

        if (!NativeTinyAsr.loadLibraries()) {
            callback.onError(new IllegalStateException("Failed to load TinyASR native library"));
            return;
        }

        long filePtr = 0L;
        try {
            NativeTinyAsr.pinBigCores();
            long modelPtr = getOrLoadModel(spec.packFile, packFile, vadFile);

            FileLog.d("Recognizing with TinyASR (" + spec.modelCode + "): " + filePath);
            filePtr = NativeTinyAsr.startFile(modelPtr, spec.modelCode, 0);

            final long activeFilePtr = filePtr;
            FormatConverter.decodeTo16kMonoFloat(filePath, (pcm, length) -> {
                NativeTinyAsr.pushFileAudio(activeFilePtr, pcm, length);
                drainChunks(activeFilePtr, callback);
            });

            NativeTinyAsr.finishFile(filePtr);
            drainChunks(filePtr, callback);
            callback.onCompleted("");
        } catch (Exception e) {
            FileLog.e("Failed to recognize with TinyASR", e);
            callback.onError(e);
        } finally {
            if (filePtr != 0L) {
                NativeTinyAsr.freeFile(filePtr);
            }
        }
    }

    private long getOrLoadModel(String packKey, File packFile, File vadFile) {
        synchronized (modelLoadLock) {
            Long existing = loadedModels.get(packKey);
            if (existing != null && existing != 0L) {
                return existing;
            }

            // Keep at most one resident model pack in memory (~46-120 MiB).
            for (Long ptr : loadedModels.values()) {
                if (ptr != null && ptr != 0L) {
                    NativeTinyAsr.freeModel(ptr);
                }
            }
            loadedModels.clear();

            File paraFile = new File(modelsDir, PARA_FILE);
            String paraPath = (paraFile.exists() && paraFile.length() > 0) ? paraFile.getAbsolutePath() : null;

            FileLog.d("Loading TinyASR model: " + packKey);
            long loaded = NativeTinyAsr.loadModel(packFile.getAbsolutePath(), vadFile.getAbsolutePath(), paraPath, 0);
            if (loaded == 0L) {
                throw new IllegalStateException("Failed to load TinyASR model: " + packKey);
            }
            loadedModels.put(packKey, loaded);
            FileLog.d("TinyASR model loaded: " + packKey);
            return loaded;
        }
    }

    private static void drainChunks(long filePtr, VoiceRecognitionController.RecognitionCallback callback) {
        String chunk;
        while ((chunk = NativeTinyAsr.nextFileChunk(filePtr)) != null) {
            if (!TextUtils.isEmpty(chunk)) {
                callback.onChunk(chunk);
            }
        }
    }

    @Override
    public void unloadModels() {
        synchronized (modelLoadLock) {
            for (Long ptr : loadedModels.values()) {
                if (ptr != null && ptr != 0L) {
                    NativeTinyAsr.freeModel(ptr);
                }
            }
            loadedModels.clear();
        }
    }

    @Override
    public boolean hasLoadedModels() {
        return !loadedModels.isEmpty();
    }

    @Override
    public void close() {
        unloadModels();
    }
}
