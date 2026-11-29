package com.exteragram.messenger.preferences

import android.os.Build
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import org.icegram.messenger.xray.XrayController
import org.icegram.messenger.xray.XrayAutomation
import org.icegram.messenger.xray.XrayAutomationSettings
import org.icegram.messenger.xray.XrayVpnController
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController.formatString
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.text.DateFormat
import java.util.ArrayList
import java.util.Date
import org.json.JSONObject

class XrayPreferencesActivity : BasePreferencesActivity() {
    private enum class Item { ENABLED, ADD, REFRESH, SERVICE, AUTOMATION }
    private val controller = XrayController.getInstance()
    private val subscriptions = ArrayList<String>()
    private val nodes = ArrayList<String>()
    private var showService = false
    private val listener = Runnable { if (fragmentView != null) listView.adapter?.update(true) }

    override fun getTitle(): String = getString(R.string.IcegramXray)

    override fun onResume() {
        super.onResume()
        controller.addListener(listener)
        controller.command("state", "", false) { success ->
            if (!success && fragmentView != null) showResult(false)
        }
    }

    override fun onPause() {
        controller.removeListener(listener)
        super.onPause()
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val state = controller.snapshot
        items.add(uCheck(Item.ENABLED, getString(R.string.IcegramXrayEnabled), controller.isEnabled,
            getString(R.string.IcegramXrayInfo)))
        items.add(uButton(Item.ADD, getString(R.string.IcegramXrayAdd)))
        items.add(uButton(Item.REFRESH, getString(R.string.IcegramXrayRefresh),
            value = if (controller.isBusy) getString(R.string.IcegramXrayBusy) else null))
        items.add(uButton(Item.AUTOMATION, getString(R.string.IcegramXrayAutomation)))
        items.add(UItem.asShadow(routeStatus()))
        val last = state.optLong("lastRefresh")
        val summary = if (!XrayController.isSupported()) getString(R.string.IcegramXrayArm64Only)
        else if (last <= 0) getString(R.string.IcegramXrayNever)
        else formatString(R.string.IcegramXraySummary,
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(last)),
            getString(when (state.optString("status")) {
                "ok" -> R.string.IcegramXrayUpdated
                "partial" -> R.string.IcegramXrayPartial
                "empty" -> R.string.IcegramXrayEmpty
                else -> R.string.IcegramXrayFailed
            }), state.optInt("available"), state.optInt("failed"))
        items.add(UItem.asShadow(summary))

        items.add(UItem.asHeader(getString(R.string.IcegramXraySubscriptions)))
        subscriptions.clear()
        state.optJSONArray("subscriptions")?.let { values ->
            for (index in 0 until values.length()) {
                val subscription = values.optJSONObject(index) ?: continue
                subscriptions.add(subscription.optString("id"))
                items.add(uButton(1000 + subscriptions.lastIndex, subscription.optString("label"),
                    subtext = subscriptionInfo(subscription.optJSONObject("userInfo")), searchable = false))
            }
        }
        if (subscriptions.isEmpty()) items.add(UItem.asShadow(getString(R.string.IcegramXrayEmpty)))
        else items.add(UItem.asShadow())

        items.add(UItem.asHeader(getString(R.string.IcegramXrayNodes)))
        nodes.clear()
        state.optJSONArray("nodes")?.let { values ->
            val entries = (0 until values.length()).mapNotNull { values.optJSONObject(it) }
            for (node in entries.filter { !it.optBoolean("service") }.sortedBy {
                it.optLong("ping", -1).let { ping -> if (ping > 0) ping else Long.MAX_VALUE }
            }) {
                val id = node.optString("id")
                val ping = node.optLong("ping", -1)
                nodes.add(id)
                val label = (if (node.optBoolean("favorite")) "★ " else "") + node.optString("name")
                items.add(uCheck(2000 + nodes.lastIndex, label,
                    controller.isEnabled && id == controller.selectedId,
                    if (ping > 0) formatString(R.string.IcegramXrayPing, ping)
                    else getString(R.string.IcegramXrayUnavailable), searchable = false))
            }
            val service = entries.filter { it.optBoolean("service") }
            if (service.isNotEmpty()) {
                items.add(uButton(Item.SERVICE, getString(R.string.IcegramXrayService), value = service.size.toString()))
                if (showService) for (node in service) {
                    items.add(UItem.asShadow(node.optString("name")))
                }
            }
        }
        items.add(UItem.asShadow(getString(R.string.IcegramXrayPrivacy)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (controller.isBusy && !(item.id == Item.ENABLED.ordinal + 1 && controller.isEnabled)) return
        when {
            item.id == Item.ENABLED.ordinal + 1 -> controller.setEnabled(!controller.isEnabled, ::showResult)
            item.id == Item.ADD.ordinal + 1 -> addSubscription()
            item.id == Item.REFRESH.ordinal + 1 -> controller.refresh(false, ::showResult)
            item.id == Item.SERVICE.ordinal + 1 -> { showService = !showService; listView.adapter?.update(true) }
            item.id == Item.AUTOMATION.ordinal + 1 -> presentFragment(XrayAutomationPreferencesActivity())
            item.id in 1000 until 1000 + subscriptions.size -> {
                val id = subscriptions[item.id - 1000]
                val context = parentActivity ?: return
                showDialog(AlertDialog.Builder(context)
                    .setItems(arrayOf(getString(R.string.IcegramXrayRename), getString(R.string.IcegramXrayDelete))) { _, which ->
                        if (which == 0) renameSubscription(id)
                        else showDialog(AlertDialog.Builder(context).setTitle(getString(R.string.IcegramXrayDelete))
                            .setMessage(getString(R.string.IcegramXrayDeleteConfirm))
                            .setPositiveButton(getString(R.string.Delete)) { _, _ ->
                                controller.command("delete", id, false, ::showResult)
                            }.setNegativeButton(getString(R.string.Cancel), null).create())
                    }.create())
            }
            item.id in 2000 until 2000 + nodes.size -> controller.select(nodes[item.id - 2000], ::showResult)
        }
    }

    override fun onLongClick(item: UItem, view: View, position: Int, x: Float, y: Float): Boolean {
        if (item.id !in 2000 until 2000 + nodes.size || controller.isBusy) return false
        val context = parentActivity ?: return false
        val id = nodes[item.id - 2000]
        val pinned = XrayAutomationSettings.pinned() == id
        showDialog(AlertDialog.Builder(context).setItems(arrayOf(
            getString(R.string.IcegramXraySelectPin), getString(R.string.IcegramXrayFavorite),
            getString(if (pinned) R.string.IcegramXrayUnpin else R.string.Cancel))) { _, which ->
            when (which) {
                0 -> controller.select(id, ::showResult)
                1 -> controller.command("favorite", id, false, ::showResult)
                2 -> if (pinned) { XrayAutomationSettings.pin(""); XrayAutomation.getInstance().settingsChanged() }
            }
        }.create())
        return true
    }

    companion object {
        fun routeStatus(): String {
            if (XrayVpnController.isPaused()) return getString(R.string.IcegramXrayVpnPaused)
            val automation = XrayAutomation.getInstance()
            val tier = getString(when (automation.tier()) {
                "XRAY" -> R.string.IcegramXrayTierXray
                "AUTO" -> R.string.IcegramXrayTierAuto
                "DIRECT" -> R.string.IcegramXrayTierDirect
                "BLOCKED" -> R.string.IcegramXrayTierBlocked
                else -> R.string.IcegramXrayTierOff
            })
            val reason = getString(when (automation.reason()) {
                "xray_failed" -> R.string.IcegramXrayReasonXray
                "auto_failed" -> R.string.IcegramXrayReasonAuto
                "upper_stable" -> R.string.IcegramXrayReasonRecovered
                "direct_blocked" -> R.string.IcegramXrayReasonBlocked
                "manual" -> R.string.IcegramXrayReasonManual
                else -> R.string.IcegramXrayReasonSelected
            })
            return formatString(R.string.IcegramXrayRouteStatus, tier, reason)
        }
    }

    private fun subscriptionInfo(info: JSONObject?): String {
        val parts = ArrayList<String>()
        if (info != null && info.has("remaining")) parts.add(formatString(R.string.IcegramXrayRemaining,
            String.format(java.util.Locale.getDefault(), "%.2f", info.optLong("remaining") / 1073741824.0)))
        if (info != null && info.optLong("expire") > 0) parts.add(formatString(R.string.IcegramXrayExpires,
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(info.optLong("expire") * 1000))))
        return if (parts.isEmpty()) getString(R.string.IcegramXrayNoUserInfo) else parts.joinToString(", ")
    }

    private fun renameSubscription(id: String) {
        val context = parentActivity ?: return
        val input = EditText(context).apply {
            setSingleLine(true)
            isSaveEnabled = false
            filters = arrayOf(android.text.InputFilter.LengthFilter(64))
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            setPadding(AndroidUtilities.dp(24f), AndroidUtilities.dp(12f), AndroidUtilities.dp(24f), AndroidUtilities.dp(12f))
        }
        showDialog(AlertDialog.Builder(context).setTitle(getString(R.string.IcegramXrayRename)).setView(input)
            .setPositiveButton(getString(R.string.Save)) { _, _ -> controller.rename(id, input.text.toString(), ::showResult) }
            .setNegativeButton(getString(R.string.Cancel), null).create())
    }

    private fun addSubscription() {
        val context = parentActivity ?: return
        if (!XrayController.isSupported()) { showResult(false); return }
        val input = EditText(context).apply {
            setSingleLine(true)
            hint = getString(R.string.IcegramXrayUrlHint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            transformationMethod = PasswordTransformationMethod.getInstance()
            isSaveEnabled = false
            if (Build.VERSION.SDK_INT >= 26) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint))
            setPadding(AndroidUtilities.dp(24f), AndroidUtilities.dp(12f), AndroidUtilities.dp(24f), AndroidUtilities.dp(12f))
        }
        val dialog = AlertDialog.Builder(context).setTitle(getString(R.string.IcegramXrayAdd))
            .setView(input)
            .setPositiveButton(getString(R.string.Add)) { _, _ ->
                val address = input.text.toString().trim()
                input.text.clear()
                controller.command("add", address, false) { success ->
                    if (success) controller.refresh(false, ::showResult) else showResult(false)
                }
            }.setNegativeButton(getString(R.string.Cancel)) { _, _ -> input.text.clear() }.create()
        dialog.setOnDismissListener { input.text.clear() }
        showDialog(dialog)
    }

    private fun showResult(success: Boolean) {
        if (fragmentView == null || parentActivity == null) return
        listView.adapter?.update(true)
        BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
            getString(if (success) R.string.IcegramXrayDone else R.string.IcegramXrayFailed)).show()
    }
}
