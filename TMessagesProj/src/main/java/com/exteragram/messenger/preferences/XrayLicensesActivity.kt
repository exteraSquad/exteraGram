package com.exteragram.messenger.preferences

import android.view.View
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.Utilities
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class XrayLicensesActivity : BasePreferencesActivity() {
    private val entries = arrayListOf(
        "Xray" to "NOTICE.txt",
        "Xray-core · MPL-2.0" to "Xray-core-MPL-2.0.txt",
        "libXray · MIT" to "libXray-MIT.txt",
        "Go · BSD" to "Go-BSD.txt",
        "gomobile · BSD" to "gomobile-BSD.txt"
    )
    private var loading = false

    override fun getTitle(): String = getString(R.string.IcegramXrayCredits)

    override fun onResume() {
        super.onResume()
        if (loading) return
        loading = true
        val context = parentActivity ?: return
        Utilities.globalQueue.postRunnable {
            val modules = ArrayList<Pair<String, String>>()
            try {
                val audit = context.assets.open("xray-licenses/audit.json").bufferedReader().use { JSONObject(it.readText()) }
                val values = audit.getJSONArray("modules")
                for (index in 0 until values.length()) {
                    val item = values.getJSONObject(index)
                    val file = item.getString("file")
                    if (file.startsWith("third-party/")) modules.add(item.getString("module") to file)
                }
            } catch (_: Exception) {
            }
            AndroidUtilities.runOnUIThread {
                entries.addAll(modules)
                if (fragmentView != null) listView.adapter?.update(true)
            }
        }
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asShadow(getString(R.string.IcegramXrayCreditsInfo)))
        entries.forEachIndexed { index, entry -> items.add(uButton(100 + index, entry.first, searchable = false)) }
        items.add(UItem.asShadow())
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        val entry = entries.getOrNull(item.id - 100) ?: return
        val context = parentActivity ?: return
        Utilities.globalQueue.postRunnable {
            val text = try {
                context.assets.open("xray-licenses/" + entry.second).bufferedReader().use { it.readText() }
            } catch (_: Exception) {
                getString(R.string.IcegramXrayFailed)
            }
            AndroidUtilities.runOnUIThread {
                val activity = parentActivity
                if (activity != null && fragmentView != null) showDialog(AlertDialog.Builder(activity)
                    .setTitle(entry.first).setMessage(text).setPositiveButton(getString(R.string.OK), null).create())
            }
        }
    }
}
