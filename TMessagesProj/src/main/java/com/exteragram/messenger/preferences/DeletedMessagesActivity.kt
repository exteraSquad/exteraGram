/* icegram additions. Licensed under GPL-3.0-or-later. */
package com.exteragram.messenger.preferences

import android.view.View
import org.icegram.messenger.DeletedMessageEntry
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.MessagesController
import org.telegram.messenger.MessagesStorage
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class DeletedMessagesActivity(private val dialogId: Long = 0L) : BasePreferencesActivity() {
    private enum class Item {
        PREVIOUS, NEXT;
        val id: Int = ordinal + 1
    }

    private companion object {
        const val PAGE_SIZE = 25
        const val ENTRY_ID_START = 100
    }

    private val entries = ArrayList<DeletedMessageEntry>()
    private var page = 0
    private var hasNext = false
    private var loading = false

    override fun getTitle(): String = getString(R.string.IcegramDeletedMessages)

    override fun onResume() {
        super.onResume()
        loadPage()
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asHeader(getString(R.string.IcegramDeletedMessages)))
        if (loading) {
            items.add(UItem.asShadow(getString(R.string.IcegramDeletedMessagesLoading)))
            return
        }
        if (entries.isEmpty()) {
            items.add(UItem.asShadow(getString(R.string.IcegramDeletedMessagesEmpty)))
        } else {
            entries.forEachIndexed { index, entry ->
                val peer = MessagesController.getInstance(currentAccount).getPeerName(entry.dialogId)
                val summary = entry.text.takeIf { it.isNotBlank() } ?: entry.mediaType.takeIf { it.isNotBlank() }
                    ?: getString(R.string.IcegramDeletedMessagesNoText)
                val subtitle = LocaleController.formatString(
                    R.string.IcegramDeletedMessagesInfo,
                    entry.messageId,
                    LocaleController.formatDateTime(entry.deletedAt.toLong(), true)
                )
                items.add(uButton(ENTRY_ID_START + index, peer, subtext = "$subtitle · $summary"))
            }
        }
        if (page > 0) items.add(uButton(Item.PREVIOUS, getString(R.string.IcegramDeletedMessagesPrevious)))
        if (hasNext) items.add(uButton(Item.NEXT, getString(R.string.IcegramDeletedMessagesNext)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when {
            item.id == Item.PREVIOUS.id && page > 0 -> {
                page--
                loadPage()
            }
            item.id == Item.NEXT.id && hasNext -> {
                page++
                loadPage()
            }
            item.id >= ENTRY_ID_START -> {
                val index = item.id - ENTRY_ID_START
                if (index in entries.indices) showEntry(entries[index])
            }
        }
    }

    private fun loadPage() {
        if (loading) return
        loading = true
        listView.adapter?.update(true)
        MessagesStorage.getInstance(currentAccount).loadDeletedMessagesPage(page * PAGE_SIZE, PAGE_SIZE + 1, dialogId) { result ->
            entries.clear()
            entries.addAll(result.take(PAGE_SIZE))
            hasNext = result.size > PAGE_SIZE
            loading = false
            listView.adapter?.update(true)
        }
    }

    private fun showEntry(entry: DeletedMessageEntry) {
        val peer = MessagesController.getInstance(currentAccount).getPeerName(entry.dialogId)
        val media = entry.mediaType.ifBlank { getString(R.string.IcegramDeletedMessagesNoMedia) }
        val localFile = entry.mediaPath?.takeIf { it.isNotBlank() } ?: getString(R.string.IcegramDeletedMessagesNoFile)
        val text = entry.text.ifBlank { getString(R.string.IcegramDeletedMessagesNoText) }
        val details = LocaleController.formatString(
            R.string.IcegramDeletedMessagesDetails,
            peer,
            entry.messageId,
            LocaleController.formatDateTime(entry.messageDate.toLong(), true),
            LocaleController.formatDateTime(entry.deletedAt.toLong(), true),
            entry.senderId,
            media,
            localFile,
            text
        )
        showDialog(AlertDialog.Builder(context, resourceProvider).apply {
            setTitle(getString(R.string.IcegramDeletedMessages))
            setMessage(details)
            setPositiveButton(getString(R.string.IcegramDeletedMessagesClose), null)
        }.create())
    }
}
