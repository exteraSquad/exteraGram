package com.exteragram.messenger.utils.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.google.android.material.color.MaterialColors
import org.telegram.messenger.R
import com.google.android.material.R as MaterialR

object VovaMaterialSymbols {
    private val icons = mapOf(
        "home" to R.drawable.vova_symbol_home,
        "chat" to R.drawable.vova_symbol_chat,
        "settings" to R.drawable.vova_symbol_settings,
        "search" to R.drawable.vova_symbol_search,
        "person" to R.drawable.vova_symbol_person,
        "add" to R.drawable.vova_symbol_add,
        "close" to R.drawable.vova_symbol_close,
        "menu" to R.drawable.vova_symbol_menu,
        "send" to R.drawable.vova_symbol_send,
        "edit" to R.drawable.vova_symbol_edit,
        "delete" to R.drawable.vova_symbol_delete,
        "more_vert" to R.drawable.vova_symbol_more_vert,
        "arrow_back" to R.drawable.vova_symbol_arrow_back,
        "check" to R.drawable.vova_symbol_check,
        "notifications" to R.drawable.vova_symbol_notifications,
        "call" to R.drawable.vova_symbol_call,
        "photo_camera" to R.drawable.vova_symbol_photo_camera,
        "attach_file" to R.drawable.vova_symbol_attach_file,
        "mic" to R.drawable.vova_symbol_mic,
        "image" to R.drawable.vova_symbol_image,
        "info" to R.drawable.vova_symbol_info,
        "help" to R.drawable.vova_symbol_help,
        "favorite" to R.drawable.vova_symbol_favorite,
        "star" to R.drawable.vova_symbol_star,
        "refresh" to R.drawable.vova_symbol_refresh,
        "download" to R.drawable.vova_symbol_download,
        "folder" to R.drawable.vova_symbol_folder,
        "bookmark" to R.drawable.vova_symbol_bookmark,
        "play_arrow" to R.drawable.vova_symbol_play_arrow,
        "pause" to R.drawable.vova_symbol_pause,
        "person_add" to R.drawable.vova_symbol_person_add,
        "group" to R.drawable.vova_symbol_group,
        "videocam" to R.drawable.vova_symbol_videocam,
        "lock" to R.drawable.vova_symbol_lock,
        "language" to R.drawable.vova_symbol_language,
        "palette" to R.drawable.vova_symbol_palette,
        "dark_mode" to R.drawable.vova_symbol_dark_mode,
        "light_mode" to R.drawable.vova_symbol_light_mode,
        "contacts" to R.drawable.vova_symbol_contacts,
        "done" to R.drawable.vova_symbol_done
    )

    @JvmStatic
    fun names(): Set<String> = icons.keys

    @JvmStatic
    fun drawable(context: Context, name: String, tintAttribute: Int = MaterialR.attr.colorOnSurface): Drawable? {
        val resource = icons[name] ?: return null
        val drawable = ContextCompat.getDrawable(context, resource) ?: return null
        val wrapped = DrawableCompat.wrap(drawable).mutate()
        val color = MaterialColors.getColor(context, tintAttribute, Color.BLACK)
        DrawableCompat.setTint(wrapped, color)
        return wrapped
    }

    @JvmStatic
    fun image(context: Context, name: String, description: CharSequence? = name, tintAttribute: Int = MaterialR.attr.colorOnSurface): ImageView =
        ImageView(context).apply {
            setImageDrawable(drawable(context, name, tintAttribute))
            contentDescription = description
            imageTintList = ColorStateList.valueOf(MaterialColors.getColor(context, tintAttribute, Color.BLACK))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
}
