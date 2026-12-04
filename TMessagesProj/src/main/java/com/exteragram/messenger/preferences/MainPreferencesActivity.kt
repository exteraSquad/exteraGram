/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.preferences

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View
import com.exteragram.messenger.plugins.PluginsController
import com.exteragram.messenger.plugins.ui.PluginsActivity
import com.exteragram.messenger.preferences.appearance.AppearancePreferencesActivity
import com.exteragram.messenger.preferences.chats.ChatsPreferencesActivity
import com.exteragram.messenger.preferences.components.HeaderSettingsCell
import com.exteragram.messenger.useSystemIconShape
import com.exteragram.messenger.utils.ui.material.M3ESettingsViews
import com.exteragram.messenger.utils.ui.material.Material3ExpressiveUi
import com.exteragram.messenger.utils.addIf
import com.exteragram.messenger.utils.system.VibratorUtils
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.BuildVars
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.LaunchActivity
import java.util.ArrayList

class MainPreferencesActivity : BasePreferencesActivity() {

    enum class PreferenceItem {
        HEADER_CELL,
        GENERAL_CATEGORY,
        APPEARANCE_CATEGORY,
        CHATS_CATEGORY,
        PLUGINS_CATEGORY,
        OTHER_CATEGORY,
        CHANNEL,
        FORUM,
        CROWDIN,
        COMMUNITY,
        SOURCE_CODE;

        val id: Int = ordinal + 1
    }

    private lateinit var headerSettingsCell: HeaderSettingsCell
    private var heroCard: M3ESettingsViews.HeroCardView? = null
    private var tileGrid: M3ESettingsViews.TileGridView? = null

    override fun getTitle(): String = getString(R.string.Preferences)
    override fun needHideTitle(): Boolean = true

    override fun createView(context: Context): View {
        headerSettingsCell = HeaderSettingsCell(context)
        fragmentView = super.createView(context)
        if (parentLayout?.isRightLayout == true) actionBar.setBackButtonImage(R.drawable.ic_ab_close)
        return fragmentView
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        if (Material3ExpressiveUi.isEnabled()) {
            fillExpressiveItems(items)
        } else {
            fillClassicItems(items)
        }

    }

    private fun fillClassicItems(items: ArrayList<UItem>) {
        items.add(UItem.asCustomShadow(headerSettingsCell, 198).setId(PreferenceItem.HEADER_CELL.id))
        items.add(UItem.asHeader(getString(R.string.Categories)))
        items.add(uButton(PreferenceItem.GENERAL_CATEGORY, getString(R.string.General), R.drawable.msg_media, linkAlias = "general"))
        items.add(uButton(PreferenceItem.APPEARANCE_CATEGORY, getString(R.string.Appearance), R.drawable.msg_theme, linkAlias = "appearance"))
        items.add(uButton(PreferenceItem.CHATS_CATEGORY, getString(R.string.SearchAllChatsShort), R.drawable.msg_discussion, linkAlias = "chats"))
        items.addIf(PluginsController.isPluginEngineSupported(), uButton(PreferenceItem.PLUGINS_CATEGORY, getString(R.string.Plugins), R.drawable.msg_plugins, linkAlias = "plugins"))
        items.add(uButton(PreferenceItem.OTHER_CATEGORY, getString(R.string.LocalOther), R.drawable.msg_fave, linkAlias = "other"))
        items.add(UItem.asShadow())
    }

    /** Material 3 Expressive: a hero card with the logo and quick links, then the categories as tiles. */
    private fun fillExpressiveItems(items: ArrayList<UItem>) {
        val context = context ?: return
        val hero = heroCard ?: M3ESettingsViews.HeroCardView(context, resourceProvider).also { card ->
            heroCard = card
            // the title is hidden here, so the card sits right under the action bar
            card.setPadding(AndroidUtilities.dp(12f), AndroidUtilities.dp(24f), AndroidUtilities.dp(12f), AndroidUtilities.dp(6f))
            card.setSubtitle(BuildVars.BUILD_VERSION_STRING)
            card.setShowArrow(false)
            card.setOnCardClick { if (!BuildVars.PM_BUILD) (parentActivity as? LaunchActivity)?.checkAppUpdate(true) }
            card.addChip(getString(R.string.ProfileChannel), false) { messagesController.openByUserName(CHANNEL_USERNAME, this, 1) }
            card.addChip(getString(R.string.SearchAllChatsShort), false) { messagesController.openByUserName(FORUM_USERNAME, this, 1) }
        }
        items.add(UItem.asCustomShadow(hero).setId(PreferenceItem.HEADER_CELL.id))

        val grid = tileGrid ?: M3ESettingsViews.TileGridView(context, resourceProvider).also { grid ->
            tileGrid = grid
            grid.setOnTileClick { tile ->
                when (PreferenceItem.entries.getOrNull(tile.id - 1)) {
                    PreferenceItem.GENERAL_CATEGORY -> presentFragment(GeneralPreferencesActivity())
                    PreferenceItem.APPEARANCE_CATEGORY -> presentFragment(AppearancePreferencesActivity())
                    PreferenceItem.CHATS_CATEGORY -> presentFragment(ChatsPreferencesActivity())
                    PreferenceItem.PLUGINS_CATEGORY -> presentFragment(PluginsActivity())
                    PreferenceItem.OTHER_CATEGORY -> presentFragment(OtherPreferencesActivity())
                    else -> {}
                }
            }
        }
        val plugins = PluginsController.isPluginEngineSupported()
        val tiles = ArrayList<M3ESettingsViews.Tile>()
        // five categories: Appearance gets a row of its own above a 2×2 grid; four: a plain 2×2 grid
        tiles.add(M3ESettingsViews.Tile(PreferenceItem.APPEARANCE_CATEGORY.id, R.drawable.msg_theme, getString(R.string.Appearance), getString(R.string.M3ETileAppearance), M3ESettingsViews.TONE_PRIMARY, plugins))
        tiles.add(M3ESettingsViews.Tile(PreferenceItem.GENERAL_CATEGORY.id, R.drawable.msg_media, getString(R.string.General), getString(R.string.M3ETileGeneral), M3ESettingsViews.TONE_BLUE, false))
        tiles.add(M3ESettingsViews.Tile(PreferenceItem.CHATS_CATEGORY.id, R.drawable.msg_discussion, getString(R.string.SearchAllChatsShort), getString(R.string.M3ETileExteraChats), M3ESettingsViews.TONE_TEAL, false))
        if (plugins) {
            tiles.add(M3ESettingsViews.Tile(PreferenceItem.PLUGINS_CATEGORY.id, R.drawable.msg_plugins, getString(R.string.Plugins), getString(R.string.M3ETilePlugins), M3ESettingsViews.TONE_PURPLE, false))
        }
        tiles.add(M3ESettingsViews.Tile(PreferenceItem.OTHER_CATEGORY.id, R.drawable.msg_fave, getString(R.string.LocalOther), getString(R.string.M3ETileOther), M3ESettingsViews.TONE_ORANGE, false))
        grid.setTiles(tiles)
        items.add(UItem.asCustomShadow(grid))
        items.add(UItem.asShadow())
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > PreferenceItem.entries.size) return
        val clickedItem = PreferenceItem.entries[item.id - 1]
        when (clickedItem) {
            PreferenceItem.HEADER_CELL -> if (!BuildVars.PM_BUILD) (parentActivity as? LaunchActivity)?.checkAppUpdate(true)
            PreferenceItem.GENERAL_CATEGORY -> presentFragment(GeneralPreferencesActivity())
            PreferenceItem.APPEARANCE_CATEGORY -> presentFragment(AppearancePreferencesActivity())
            PreferenceItem.CHATS_CATEGORY -> presentFragment(ChatsPreferencesActivity())
            PreferenceItem.PLUGINS_CATEGORY -> presentFragment(PluginsActivity())
            PreferenceItem.OTHER_CATEGORY -> presentFragment(OtherPreferencesActivity())
            else -> {}
        }
    }

    override fun onLongClick(item: UItem, view: View, position: Int, x: Float, y: Float): Boolean {
        if (item.id <= 0 || item.id > PreferenceItem.entries.size) return false
        val clickedItem = PreferenceItem.entries[item.id - 1]
        if (clickedItem == PreferenceItem.HEADER_CELL) {
            useSystemIconShape = !useSystemIconShape
            view.performHapticFeedback(VibratorUtils.getType(HapticFeedbackConstants.KEYBOARD_TAP), HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
            view.invalidate()
            return true
        }
        return super.onLongClick(item, view, position, x, y)
    }

    override fun getListTopPadding(topInset: Int): Int =
        topInset + ActionBar.getCurrentActionBarHeight() - AndroidUtilities.dp(20f)

    private companion object {
        const val CHANNEL_USERNAME = "exteraGram"
        const val FORUM_USERNAME = "exteraForum"
    }
}
