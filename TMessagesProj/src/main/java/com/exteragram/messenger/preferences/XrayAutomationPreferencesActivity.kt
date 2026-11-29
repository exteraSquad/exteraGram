package com.exteragram.messenger.preferences

import android.view.View
import org.icegram.messenger.xray.XrayAutomation
import org.icegram.messenger.xray.XrayAutomationSettings
import org.icegram.messenger.xray.XrayController
import org.telegram.messenger.LocaleController.formatString
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class XrayAutomationPreferencesActivity : BasePreferencesActivity() {
    private enum class Item { AUTO, UNPIN, INTERVAL, SENSITIVITY, LADDER, DIRECT, VPN }
    private val controller = XrayController.getInstance()
    private val listener = Runnable { if (fragmentView != null) listView.adapter?.update(true) }

    override fun getTitle(): String = getString(R.string.IcegramXrayAutomation)

    override fun onResume() {
        super.onResume()
        controller.addListener(listener)
    }

    override fun onPause() {
        controller.removeListener(listener)
        super.onPause()
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val pinned = XrayAutomationSettings.pinned().isNotEmpty()
        items.add(uCheck(Item.AUTO, getString(R.string.IcegramXrayAutoSelect), XrayAutomationSettings.autoSelect() && !pinned,
            getString(if (pinned) R.string.IcegramXrayPinnedInfo else R.string.IcegramXrayAutoSelectInfo)))
        if (pinned) items.add(uButton(Item.UNPIN, getString(R.string.IcegramXrayUnpin)))
        items.add(uButton(Item.INTERVAL, getString(R.string.IcegramXrayInterval),
            value = formatString(R.string.IcegramXrayMinutes, XrayAutomationSettings.interval())))
        items.add(uButton(Item.SENSITIVITY, getString(R.string.IcegramXraySensitivity),
            value = sensitivityLabel(XrayAutomationSettings.sensitivity())))
        items.add(UItem.asShadow(getString(R.string.IcegramXrayScheduleInfo)))
        items.add(uCheck(Item.LADDER, getString(R.string.IcegramXrayLadder), XrayAutomationSettings.ladder(),
            getString(R.string.IcegramXrayLadderInfo)))
        items.add(uCheck(Item.DIRECT, getString(R.string.IcegramXrayAllowDirect), XrayAutomationSettings.allowDirect()))
        items.add(UItem.asShadow(getString(R.string.IcegramXrayRotationInfo)))
        items.add(uCheck(Item.VPN, getString(R.string.IcegramXrayPauseVpn), XrayAutomationSettings.pauseVpn(),
            getString(R.string.IcegramXrayPauseVpnInfo)))
        items.add(UItem.asShadow(XrayPreferencesActivity.routeStatus()))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            Item.AUTO.ordinal + 1 -> XrayAutomationSettings.setBoolean("autoSelect", !XrayAutomationSettings.autoSelect())
            Item.UNPIN.ordinal + 1 -> XrayAutomationSettings.pin("")
            Item.LADDER.ordinal + 1 -> XrayAutomationSettings.setBoolean("ladder", !XrayAutomationSettings.ladder())
            Item.DIRECT.ordinal + 1 -> XrayAutomationSettings.setBoolean("allowDirect", !XrayAutomationSettings.allowDirect())
            Item.VPN.ordinal + 1 -> XrayAutomationSettings.setBoolean("pauseVpn", !XrayAutomationSettings.pauseVpn())
            Item.INTERVAL.ordinal + 1 -> {
                val context = parentActivity ?: return
                val intervals = intArrayOf(5, 15, 30)
                showDialog(AlertDialog.Builder(context).setTitle(getString(R.string.IcegramXrayInterval))
                    .setItems(intervals.map { formatString(R.string.IcegramXrayMinutes, it) }.toTypedArray()) { _, which ->
                        XrayAutomationSettings.setInterval(intervals[which]); updateSettings()
                    }.create())
                return
            }
            Item.SENSITIVITY.ordinal + 1 -> {
                val context = parentActivity ?: return
                val values = arrayOf("aggressive", "normal", "cautious")
                showDialog(AlertDialog.Builder(context).setTitle(getString(R.string.IcegramXraySensitivity))
                    .setItems(values.map(::sensitivityLabel).toTypedArray()) { _, which ->
                        XrayAutomationSettings.setSensitivity(values[which]); updateSettings()
                    }.create())
                return
            }
        }
        updateSettings()
    }

    private fun updateSettings() {
        XrayAutomation.getInstance().settingsChanged()
        listView.adapter?.update(true)
    }

    private fun sensitivityLabel(value: String): String = getString(when (value) {
        "aggressive" -> R.string.IcegramXrayAggressive
        "cautious" -> R.string.IcegramXrayCautious
        else -> R.string.IcegramXrayNormal
    })
}
