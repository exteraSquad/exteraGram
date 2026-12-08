/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts

import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import android.net.Uri
import android.os.Build
import android.util.AtomicFile
import androidx.annotation.RequiresApi
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import com.exteragram.messenger.FontMode
import com.exteragram.messenger.customFontId
import com.exteragram.messenger.fontMode
import com.exteragram.messenger.utils.ui.FontUtils
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.FileLoader
import org.telegram.messenger.FileLog
import org.telegram.messenger.LocaleController
import org.telegram.messenger.UserConfig
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.ChatActivity
import org.telegram.ui.Components.CubicBezierInterpolator
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.LaunchActivity
import org.telegram.ui.PhotoViewer
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

class FontFace(
    val file: String,
    val style: String,
    val weight: Int,
    val italic: Boolean,
    val minWeight: Int,
    val maxWeight: Int,
    val italicAxis: Boolean,
    val minSlant: Float,
    val cyrillic: Boolean,
) {
    val hasWeightAxis get() = maxWeight > minWeight
    val canSlant get() = italicAxis || minSlant < 0f
}

class CustomFont(
    val id: String,
    val name: String,
    val faces: List<FontFace>,
    val fallbacks: List<String> = emptyList(),
) {
    val isVariable get() = faces.any { it.hasWeightAxis }
    val cyrillic get() = faces.filter { !it.italic }.ifEmpty { faces }.all { it.cyrillic }
}

enum class FontRole { REGULAR, BOLD, ITALIC, BOLD_ITALIC }

class FontMeta(val family: String, val weight: Int, val italic: Boolean)

class ParsedFonts(val files: List<FontFile>, val failures: List<Int>, val meta: Map<FontFile, FontMeta> = emptyMap()) {
    val families: Map<String, List<FontFile>> get() = files.groupBy { meta[it]?.family ?: CustomFonts.familyName(it) }
}

object CustomFonts {

    private const val META_FILE = "font.json"
    private const val CYRILLIC_SAMPLE = "АБВЖЩЫЯабвжщыя"
    private const val BOLD_WEIGHT = 700
    private const val MEDIUM_WEIGHT = 500

    private const val FADE_DURATION = 220L

    private val unsafeFileChars = Regex("[\\\\/:*?\"<>|\\s]+")

    private val weightNames = mapOf(
        100 to "Thin", 200 to "ExtraLight", 300 to "Light", 400 to "Regular", 500 to "Medium",
        600 to "SemiBold", 700 to "Bold", 800 to "ExtraBold", 900 to "Black",
    )

    private val styleWeights = listOf(
        "extralight" to 200, "ultralight" to 200, "thin" to 100, "hairline" to 100, "light" to 300,
        "semibold" to 600, "demibold" to 600, "extrabold" to 800, "ultrabold" to 800,
        "black" to 900, "heavy" to 900, "medium" to 500, "bold" to 700,
    )

    @Volatile
    private var cached: List<CustomFont>? = null
    private val previews = HashMap<String, Typeface?>()

    private val root: File
        get() = File(ApplicationLoader.applicationContext.filesDir, "fonts")

    @JvmStatic
    val supportsFallbacks: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    @JvmStatic
    fun list(): List<CustomFont> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val fonts = root.listFiles()?.mapNotNull(::read)?.sortedBy { it.name.lowercase(Locale.ROOT) } ?: emptyList()
            cached = fonts
            return fonts
        }
    }

    @JvmStatic
    fun selected(): CustomFont? {
        val id = customFontId ?: return null
        return list().firstOrNull { it.id == id }
    }

    @JvmStatic
    fun find(id: String?): CustomFont? = if (id == null) null else list().firstOrNull { it.id == id }

    @JvmStatic
    fun isActive(font: CustomFont): Boolean = fontMode == FontMode.CUSTOM && customFontId == font.id

    @JvmStatic
    fun isInUse(font: CustomFont): Boolean {
        if (isActive(font)) return true
        if (fontMode != FontMode.CUSTOM) return false
        val active = selected() ?: return false
        return fallbacks(active).any { it.id == font.id }
    }

    fun fallbacks(font: CustomFont): List<CustomFont> {
        if (!supportsFallbacks) return emptyList()
        return font.fallbacks.mapNotNull { id -> if (id == font.id) null else find(id) }
    }

    fun fallbackCandidates(font: CustomFont): List<CustomFont> =
        list().filter { it.id != font.id && it.id !in font.fallbacks }

    fun setFallbacks(font: CustomFont, ids: List<String>): CustomFont {
        val updated = CustomFont(font.id, font.name, font.faces, ids.distinct().filter { it != font.id })
        synchronized(this) {
            write(File(root, font.id), updated)
            invalidate()
        }
        return updated
    }

    @JvmStatic
    fun coversCyrillic(font: CustomFont): Boolean = font.cyrillic || fallbacks(font).any { it.cyrillic }

    @JvmStatic
    fun familyName(file: FontFile): String = file.family?.takeIf(String::isNotBlank) ?: "Font"

    fun previewTypeface(font: CustomFont): Typeface? = cachedTypeface("${font.id}/preview") {
        build(font, 400, false)
    }

    fun faceTypeface(font: CustomFont, face: FontFace): Typeface? = cachedTypeface("${font.id}/${face.file}") {
        loadFile(File(File(root, font.id), face.file))
    }

    fun sampleTypeface(font: FontFile): Typeface? {
        val file = File(ApplicationLoader.applicationContext.cacheDir, "font_sample_${UUID.randomUUID()}.ttf")
        return try {
            file.writeBytes(font.normalized())
            loadFile(file)
        } catch (e: Exception) {
            FileLog.e(e)
            null
        } finally {
            file.delete()
        }
    }

    fun roles(font: CustomFont, face: FontFace): List<FontRole> {
        val roles = ArrayList<FontRole>(4)
        if (resolve(font, 400, false)?.face === face) roles.add(FontRole.REGULAR)
        if (resolve(font, MEDIUM_WEIGHT, false)?.face === face) roles.add(FontRole.BOLD)
        if (resolve(font, 400, true)?.face === face) roles.add(FontRole.ITALIC)
        if (resolve(font, MEDIUM_WEIGHT, true)?.face === face) roles.add(FontRole.BOLD_ITALIC)
        return roles
    }

    private fun cachedTypeface(key: String, create: () -> Typeface?): Typeface? = synchronized(previews) {
        if (previews.containsKey(key)) return previews[key]
        val typeface = try {
            create()
        } catch (e: Exception) {
            FileLog.e(e)
            null
        }
        previews[key] = typeface
        typeface
    }

    internal fun loadFile(file: File): Typeface? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val builder = Typeface.Builder(file)
        FontUtils.getSystemFallbackFamily()?.let(builder::setFallback)
        builder.build()
    } else {
        Typeface.createFromFile(file)
    }

    private fun invalidate() {
        cached = null
        synchronized(previews) { previews.clear() }
    }

    @JvmStatic
    fun getTypeface(assetPath: String): Typeface? {
        val font = selected() ?: return null
        val (weight, italic) = when (assetPath) {
            AndroidUtilities.TYPEFACE_ROBOTO_REGULAR -> 400 to false
            AndroidUtilities.TYPEFACE_ROBOTO_ITALIC -> 400 to true
            AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM -> MEDIUM_WEIGHT to false
            AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM_ITALIC -> MEDIUM_WEIGHT to true
            AndroidUtilities.TYPEFACE_ROBOTO_CONDENSED_BOLD -> BOLD_WEIGHT to false
            AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD,
            AndroidUtilities.TYPEFACE_NUNITO_EXTRABOLD -> 800 to false
            else -> return null
        }
        return try {
            build(font, weight, italic)
        } catch (e: Exception) {
            FileLog.e(e)
            null
        }
    }

    private class Resolved(val face: FontFace, val weight: Int, val distinct: Boolean)

    private class FaceSpec(val file: File, val settings: String?, val weight: Int, val slanted: Boolean, val distinct: Boolean)

    private fun build(font: CustomFont, weight: Int, italic: Boolean): Typeface? {
        val spec = spec(font, weight, italic) ?: return null
        val bold = weight >= MEDIUM_WEIGHT
        val fakeBold = bold && !spec.distinct
        val fakeItalic = italic && !spec.slanted
        val declared = when {
            fakeBold -> 400
            bold -> maxOf(BOLD_WEIGHT, spec.weight)
            else -> spec.weight
        }
        val base = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            buildStack(font, spec, declared, if (fakeBold) BOLD_WEIGHT else declared, weight, italic)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val builder = Typeface.Builder(spec.file)
            spec.settings?.let(builder::setFontVariationSettings)
            builder.setWeight(declared)
            builder.setItalic(spec.slanted)
            builder.build()
        } else {
            Typeface.createFromFile(spec.file)
        } ?: return null
        val style = (if (fakeBold) Typeface.BOLD else 0) or (if (fakeItalic) Typeface.ITALIC else 0)
        return if (style != 0) Typeface.create(base, style) else base
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun buildStack(font: CustomFont, spec: FaceSpec, declared: Int, wanted: Int, weight: Int, italic: Boolean): Typeface {
        val builder = Typeface.CustomFallbackBuilder(family(spec, declared))
        for (fallback in fallbacks(font)) {
            try {
                val fallbackSpec = spec(fallback, weight, italic) ?: continue
                val fakeBold = weight >= MEDIUM_WEIGHT && !fallbackSpec.distinct
                builder.addCustomFallback(family(fallbackSpec, if (fakeBold) 400 else wanted))
            } catch (e: Exception) {
                FileLog.e(e)
            }
        }
        FontUtils.getSystemFallbackFamily()?.let(builder::setSystemFallback)
        builder.setStyle(FontStyle(declared, slant(spec)))
        return builder.build()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun family(spec: FaceSpec, declared: Int): FontFamily {
        val builder = Font.Builder(spec.file)
        spec.settings?.let(builder::setFontVariationSettings)
        builder.setWeight(declared)
        builder.setSlant(slant(spec))
        return FontFamily.Builder(builder.build()).build()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun slant(spec: FaceSpec): Int =
        if (spec.slanted) FontStyle.FONT_SLANT_ITALIC else FontStyle.FONT_SLANT_UPRIGHT

    private fun spec(font: CustomFont, weight: Int, italic: Boolean): FaceSpec? {
        val resolved = resolve(font, weight, italic) ?: return null
        val face = resolved.face
        val axes = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        val settings = ArrayList<String>(2)
        if (axes && face.hasWeightAxis) settings.add("'wght' ${resolved.weight}")
        if (axes && italic && !face.italic) {
            if (face.italicAxis) {
                settings.add("'ital' 1")
            } else if (face.minSlant < 0f) {
                settings.add("'slnt' ${face.minSlant}")
            }
        }
        return FaceSpec(
            file = File(File(root, font.id), face.file),
            settings = settings.joinToString(", ").ifEmpty { null },
            weight = resolved.weight,
            slanted = face.italic || italic && face.canSlant && axes,
            distinct = resolved.distinct,
        )
    }

    private fun resolve(font: CustomFont, weight: Int, italic: Boolean): Resolved? {
        val pool = pool(font, italic)
        val regular = pick(pool, 400) ?: return null
        val regularWeight = rendered(regular, 400)
        if (weight < MEDIUM_WEIGHT) return Resolved(regular, regularWeight, true)
        val face = pick(pool, weight) ?: return null
        val faceWeight = rendered(face, weight)
        if (faceWeight > regularWeight) return Resolved(face, faceWeight, true)
        val target = regularWeight + weight - 400
        var best: Resolved? = null
        for (candidate in pool) {
            val variable = hasUsableWeightAxis(candidate)
            if ((if (variable) candidate.maxWeight else candidate.weight) <= regularWeight) continue
            val candidateWeight = if (variable) {
                target.coerceIn(maxOf(candidate.minWeight, regularWeight + 1), candidate.maxWeight)
            } else {
                candidate.weight
            }
            if (best == null || abs(candidateWeight - target) < abs(best.weight - target)) {
                best = Resolved(candidate, candidateWeight, true)
            }
        }
        return best ?: Resolved(face, faceWeight, false)
    }

    private fun hasUsableWeightAxis(face: FontFace): Boolean =
        face.hasWeightAxis && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    private fun rendered(face: FontFace, weight: Int): Int =
        if (hasUsableWeightAxis(face)) weight.coerceIn(face.minWeight, face.maxWeight) else face.weight

    private fun pool(font: CustomFont, italic: Boolean): List<FontFace> {
        val faces = font.faces
        return faces.filter { it.italic == italic }
            .ifEmpty { if (italic) faces.filter { it.canSlant } else emptyList() }
            .ifEmpty { faces.filter { !it.italic } }
            .ifEmpty { faces }
    }

    private fun pick(pool: List<FontFace>, weight: Int): FontFace? {
        pool.firstOrNull { it.hasWeightAxis && weight >= it.minWeight && weight <= it.maxWeight }?.let { return it }
        if (weight >= MEDIUM_WEIGHT) {
            pool.filter { it.weight >= weight && it.weight <= weight + 200 }.minByOrNull { it.weight }?.let { return it }
            pool.filter { it.weight >= MEDIUM_WEIGHT }.minByOrNull { abs(it.weight - weight) }?.let { return it }
        }
        return pool.minWithOrNull(compareBy({ abs(it.weight - 400) }, { it.weight }))
    }

    fun readUris(uris: List<Uri>): ParsedFonts {
        val resolver = ApplicationLoader.applicationContext.contentResolver
        return read(uris.map { uri -> { resolver.openInputStream(uri) } })
    }

    fun readFiles(files: List<File>): ParsedFonts = read(files.map { file -> { file.inputStream() } })

    private fun read(sources: List<() -> InputStream?>): ParsedFonts {
        val parsed = ArrayList<FontFile>()
        val failures = ArrayList<Int>()
        for (source in sources) {
            try {
                val bytes = source()?.use { it.readNBytesCompat(FontFile.MAX_SIZE + 1) }
                when {
                    bytes == null -> failures.add(FontFile.ERROR_INVALID)
                    bytes.size > FontFile.MAX_SIZE -> failures.add(FontFile.ERROR_TOO_LARGE)
                    else -> parsed.add(FontFile.parse(bytes))
                }
            } catch (e: FontFile.InvalidFontException) {
                failures.add(e.reason)
            } catch (e: Exception) {
                FileLog.e(e)
                failures.add(FontFile.ERROR_INVALID)
            }
        }
        return ParsedFonts(parsed, failures)
    }

    fun install(parsed: ParsedFonts, into: CustomFont? = null): ImportResult {
        val failures = ArrayList(parsed.failures)
        val imported = ArrayList<CustomFont>()
        synchronized(this) {
            val existing = list()
            val target = into?.let { font -> existing.firstOrNull { it.id == font.id } }
            val groups = if (target != null) mapOf(target.name to parsed.files) else parsed.families
            for ((name, files) in groups) {
                if (files.isEmpty()) continue
                val previous = target ?: existing.firstOrNull { it.name.equals(name, ignoreCase = true) }
                val id = previous?.id ?: UUID.randomUUID().toString()
                val dir = File(root, id)
                dir.mkdirs()
                val faces = previous?.faces?.toMutableList() ?: ArrayList()
                val obsolete = ArrayList<File>()
                val written = ArrayList<File>()
                var added = false
                for (file in files) {
                    val fileName = UUID.randomUUID().toString() + ".ttf"
                    val stored = File(dir, fileName)
                    if (!store(file, stored)) {
                        stored.delete()
                        failures.add(FontFile.ERROR_UNSUPPORTED)
                        continue
                    }
                    written.add(stored)
                    added = true
                    val meta = parsed.meta[file]
                    val weight = meta?.weight ?: effectiveWeight(file)
                    val italic = meta?.italic ?: file.italic
                    faces.firstOrNull { it.weight == weight && it.italic == italic && it.hasWeightAxis == file.hasWeightAxis }?.let {
                        faces.remove(it)
                        obsolete.add(File(dir, it.file))
                    }
                    faces.add(
                        FontFace(
                            file = fileName,
                            style = file.style?.takeIf { meta == null && it.isNotBlank() } ?: styleName(weight, italic),
                            weight = weight,
                            italic = italic,
                            minWeight = if (file.hasWeightAxis) file.minWeight else weight,
                            maxWeight = if (file.hasWeightAxis) file.maxWeight else weight,
                            italicAxis = file.hasItalicAxis,
                            minSlant = if (file.hasSlantAxis) file.minSlant else 0f,
                            cyrillic = file.supports(CYRILLIC_SAMPLE),
                        )
                    )
                }
                if (!added) {
                    if (previous == null) dir.deleteRecursively()
                    continue
                }
                val font = CustomFont(id, previous?.name ?: name, sorted(faces), previous?.fallbacks ?: emptyList())
                try {
                    write(dir, font)
                } catch (e: Exception) {
                    FileLog.e(e)
                    for (file in written) file.delete()
                    if (previous == null) dir.deleteRecursively()
                    failures.add(FontFile.ERROR_INVALID)
                    continue
                }
                for (file in obsolete) file.delete()
                imported.add(font)
            }
            invalidate()
        }
        return ImportResult(imported, failures)
    }

    fun export(font: CustomFont, faces: List<FontFace>): List<File> {
        val source = File(root, font.id)
        val target = FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE)
        val family = fileNamePart(font.name).ifEmpty { "Font" }
        val used = HashSet<String>()
        return faces.mapNotNull { face ->
            try {
                val stored = File(source, face.file)
                val style = fileNamePart(face.style)
                val base = if (font.faces.size == 1 || style.isEmpty()) family else "$family-$style"
                var name = base
                var index = 2
                while (!used.add(name.lowercase(Locale.ROOT))) name = "$base-${index++}"
                val file = File(target, name + if (isOpenTypeCff(stored)) ".otf" else ".ttf")
                stored.copyTo(file, overwrite = true)
                file
            } catch (e: Exception) {
                FileLog.e(e)
                null
            }
        }
    }

    private fun fileNamePart(text: String): String = text.replace(unsafeFileChars, "")

    private fun isOpenTypeCff(file: File): Boolean = file.inputStream().use { stream ->
        val magic = ByteArray(4)
        stream.read(magic) == 4 && String(magic, Charsets.ISO_8859_1) == "OTTO"
    }

    fun removeFace(font: CustomFont, face: FontFace): CustomFont? {
        val faces = font.faces.filter { it !== face }
        if (faces.isEmpty()) {
            delete(font)
            return null
        }
        val updated = CustomFont(font.id, font.name, faces, font.fallbacks)
        synchronized(this) {
            val dir = File(root, font.id)
            try {
                write(dir, updated)
            } catch (e: Exception) {
                FileLog.e(e)
                return font
            }
            File(dir, face.file).delete()
            invalidate()
        }
        if (isInUse(updated)) apply()
        return updated
    }

    fun delete(font: CustomFont) {
        val fallback = !isActive(font) && isInUse(font)
        synchronized(this) {
            File(root, font.id).deleteRecursively()
            invalidate()
        }
        if (customFontId == font.id) {
            customFontId = null
            if (fontMode == FontMode.CUSTOM) {
                fontMode = FontMode.SYSTEM
                apply()
            }
        } else if (fallback) {
            apply()
        }
    }

    fun select(mode: FontMode, font: CustomFont? = null) {
        if (mode == FontMode.CUSTOM) {
            customFontId = font?.id ?: return
        }
        fontMode = mode
        apply()
    }

    fun apply() {
        AndroidUtilities.clearTypefaceCache()
        FontUtils.applyDefaultTypeface()
        val activity = LaunchActivity.instance ?: return
        val fade = snapshot(activity)
        Theme.chat_msgTextPaint = null
        Theme.chat_infoPaint = null
        Theme.dialogs_countTextPaint = null
        Theme.createCommonDialogResources(activity)
        Theme.createCommonChatResources()
        Theme.reloadAllResources(activity)
        for (layout in arrayOf(activity.actionBarLayout, activity.layersActionBarLayout, activity.rightActionBarLayout)) {
            for (fragment in layout?.fragmentStack ?: continue) {
                if (fragment !is ChatActivity) continue
                for (message in fragment.messages) {
                    message.resetLayout()
                    message.forceUpdate = true
                }
            }
        }
        activity.rebuildAllFragments(true)
        if (PhotoViewer.hasInstance() && !PhotoViewer.getInstance().isVisible) {
            PhotoViewer.getInstance().destroyPhotoViewer()
        }
        fade?.run()
    }

    private fun snapshot(activity: LaunchActivity): Runnable? {
        val content = activity.drawerLayoutContainer ?: return null
        val parent = content.parent as? ViewGroup ?: return null
        if (content.width <= 0 || content.height <= 0 || !content.isLaidOut) return null
        val bitmap: Bitmap = try {
            AndroidUtilities.snapshotView(content)
        } catch (e: Throwable) {
            FileLog.e(e)
            return null
        }
        val overlay = ImageView(activity)
        overlay.setImageBitmap(bitmap)
        parent.addView(overlay, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))
        return Runnable {
            overlay.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    overlay.viewTreeObserver.removeOnPreDrawListener(this)
                    overlay.post {
                        overlay.animate().alpha(0f).setDuration(FADE_DURATION).setInterpolator(CubicBezierInterpolator.DEFAULT).withEndAction {
                            parent.removeView(overlay)
                            overlay.setImageDrawable(null)
                            bitmap.recycle()
                        }.start()
                    }
                    return true
                }
            })
            overlay.invalidate()
        }
    }

    @JvmStatic
    fun needsCyrillicWarning(font: CustomFont?): Boolean = font != null && !coversCyrillic(font) && cyrillicMatters()

    @JvmStatic
    fun cyrillicMatters(): Boolean {
        if (LocaleController.getInstance().currentLocale?.language == "ru") return true
        for (account in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
            val config = UserConfig.getInstance(account)
            if (config.isClientActivated && config.currentUser?.phone?.startsWith("7") == true) return true
        }
        return false
    }

    private fun store(font: FontFile, target: File): Boolean = try {
        target.writeBytes(font.normalized())
        loadFile(target) != null
    } catch (e: Exception) {
        FileLog.e(e)
        false
    }

    private fun styleName(weight: Int, italic: Boolean): String {
        val name = weightNames[weight] ?: weight.toString()
        return when {
            !italic -> name
            weight == 400 -> "Italic"
            else -> "$name Italic"
        }
    }

    private fun sorted(faces: List<FontFace>): List<FontFace> =
        faces.sortedWith(compareBy({ it.weight }, { it.italic }))

    private fun effectiveWeight(file: FontFile): Int {
        if (file.hasWeightAxis || file.weight != 400) return file.weight
        val style = file.style?.lowercase(Locale.ROOT)?.filter { it.isLetter() } ?: return file.weight
        return styleWeights.firstOrNull { style.contains(it.first) }?.second ?: file.weight
    }

    private fun read(dir: File): CustomFont? {
        val meta = File(dir, META_FILE)
        return try {
            val bytes = AtomicFile(meta).readFully()
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            val cyrillic = json.optBoolean("cyrillic", true)
            val array = json.getJSONArray("faces")
            val faces = ArrayList<FontFace>(array.length())
            for (i in 0 until array.length()) {
                val face = array.getJSONObject(i)
                if (!File(dir, face.getString("file")).isFile) continue
                val weight = face.getInt("weight")
                val italic = face.getBoolean("italic")
                faces.add(
                    FontFace(
                        file = face.getString("file"),
                        style = face.optString("style").ifBlank { styleName(weight, italic) },
                        weight = weight,
                        italic = italic,
                        minWeight = face.getInt("minWeight"),
                        maxWeight = face.getInt("maxWeight"),
                        italicAxis = face.getBoolean("italicAxis"),
                        minSlant = face.getDouble("minSlant").toFloat(),
                        cyrillic = face.optBoolean("cyrillic", cyrillic),
                    )
                )
            }
            val fallbacks = ArrayList<String>()
            json.optJSONArray("fallbacks")?.let { ids ->
                for (i in 0 until ids.length()) fallbacks.add(ids.getString(i))
            }
            if (faces.isEmpty()) null else CustomFont(dir.name, json.getString("name"), sorted(faces), fallbacks)
        } catch (_: FileNotFoundException) {
            null
        } catch (e: Exception) {
            FileLog.e(e)
            null
        }
    }

    private fun write(dir: File, font: CustomFont) {
        val faces = JSONArray()
        for (face in font.faces) {
            faces.put(
                JSONObject()
                    .put("file", face.file)
                    .put("style", face.style)
                    .put("cyrillic", face.cyrillic)
                    .put("weight", face.weight)
                    .put("italic", face.italic)
                    .put("minWeight", face.minWeight)
                    .put("maxWeight", face.maxWeight)
                    .put("italicAxis", face.italicAxis)
                    .put("minSlant", face.minSlant.toDouble())
            )
        }
        val payload = JSONObject()
            .put("name", font.name)
            .put("faces", faces)
            .put("fallbacks", JSONArray(font.fallbacks))
            .toString()
            .toByteArray(Charsets.UTF_8)
        val atomicFile = AtomicFile(File(dir, META_FILE))
        var stream: FileOutputStream? = null
        try {
            stream = atomicFile.startWrite()
            stream.write(payload)
            stream.flush()
            atomicFile.finishWrite(stream)
        } catch (e: Exception) {
            if (stream != null) atomicFile.failWrite(stream)
            throw e
        }
    }

    private fun InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (out.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    class ImportResult(val fonts: List<CustomFont>, val failures: List<Int>)
}
