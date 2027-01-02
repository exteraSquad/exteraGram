/* Copyright @exteraGram, 2022-2026. GPL v3, see LICENSE and ADDITIONAL_TERMS.md. */
package com.exteragram.messenger.translator;

import android.text.TextUtils;

import com.exteragram.messenger.translator.core.BaseTranslator;
import com.exteragram.messenger.translator.core.HttpTranslator;
import com.exteragram.messenger.translator.providers.TelegramTranslator;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.LanguageDetector;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.TranslateController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.Cells.Messages.ChatItemType;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.TranslateAlert2;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Account-scoped, process-local choices. Never stores a Fragment, View or cell. UI thread only. */
public final class InlineTranslationController implements NotificationCenter.NotificationCenterDelegate {
    public static final int FOLLOW = InlineTranslationState.FOLLOW;
    public static final int TRANSLATED = InlineTranslationState.TRANSLATED;
    public static final int ORIGINAL = InlineTranslationState.ORIGINAL;
    private static final InlineTranslationController[] instances = new InlineTranslationController[UserConfig.MAX_ACCOUNT_COUNT];
    private static final int BODY = 0, SUMMARY = 1, VOICE = 2, POLL = 3, RICH = 4;
    private static final long TIMEOUT_MS = 60_000;
    private static final int MAX_STORED_MESSAGES = 500;

    public static synchronized InlineTranslationController getInstance(int account) {
        if (instances[account] == null) {
            instances[account] = new InlineTranslationController(account);
        }
        return instances[account];
    }

    private final int account;
    private long lifecycleGeneration;
    private final Map<Key, Entry> entries = new LinkedHashMap<>(16, .75f, true);

    private InlineTranslationController(int account) {
        this.account = account;
        AndroidUtilities.runOnUIThread(() -> {
            NotificationCenter nc = NotificationCenter.getInstance(account);
            nc.addObserver(this, NotificationCenter.messagesDeleted);
            nc.addObserver(this, NotificationCenter.replaceMessagesObjects);
            nc.addObserver(this, NotificationCenter.appDidLogout);
        });
    }

    private static final class Key {
        final long dialog;
        final int id;
        Key(MessageObject message) { dialog = message.getDialogId(); id = message.getId(); }
        @Override public boolean equals(Object other) {
            return other instanceof Key && dialog == ((Key) other).dialog && id == ((Key) other).id;
        }
        @Override public int hashCode() { return Objects.hash(dialog, id); }
    }

    private static final class Snapshot {
        final int kind;
        final String sourceVersion;
        final String originalVersion;
        final long fastSignature;
        final boolean hasRich;
        final ArrayList<TLRPC.TL_textWithEntities> texts = new ArrayList<>();
        final TranslateController.PollText poll;
        Snapshot(MessageObject message) {
            TLRPC.Message owner = message.messageOwner;
            originalVersion = originalPayloadVersion(message);
            fastSignature = sourceMarker(message);
            hasRich = owner.rich_message != null;
            if (owner.summarizedOpen && owner.summaryText != null) {
                kind = SUMMARY;
                texts.add(copy(owner.summaryText));
                poll = null;
            } else if (owner.voiceTranscriptionOpen && owner.voiceTranscriptionFinal && !TextUtils.isEmpty(owner.voiceTranscription)) {
                kind = VOICE;
                texts.add(text(owner.voiceTranscription, null));
                poll = null;
            } else if (message.isPoll()) {
                kind = POLL;
                poll = copyPoll(message);
                if (poll != null) {
                    texts.add(copy(poll.question));
                    for (TLRPC.PollAnswer answer : poll.answers) texts.add(copy(answer.text));
                    if (poll.solution != null) texts.add(copy(poll.solution));
                }
            } else if (message.type == MessageObject.TYPE_ARTICLE) {
                kind = RICH;
                poll = null;
            } else {
                kind = BODY;
                poll = null;
                texts.add(text(message.hasExtendedMedia() ? owner.media.description : owner.message, owner.entities));
            }
            StringBuilder version = new StringBuilder().append(originalVersion).append(':').append(kind).append(':').append(owner.edit_date)
                .append(':').append(owner.summarizedOpen).append(':').append(owner.voiceTranscriptionOpen).append(':').append(owner.voiceTranscriptionFinal);
            for (TLRPC.TL_textWithEntities item : texts) version.append(':').append(encoded(item));
            if (poll != null) {
                for (TLRPC.PollAnswer answer : poll.answers) version.append(':').append(Arrays.toString(answer.option));
            }
            if (kind == RICH && owner.rich_message != null) version.append(':').append(encoded(owner.rich_message));
            sourceVersion = version.toString();
        }
        private static TranslateController.PollText copyPoll(MessageObject message) {
            TranslateController.PollText original = TranslateController.PollText.fromMessage(message);
            if (original == null) return null;
            TranslateController.PollText result = new TranslateController.PollText();
            result.question = original.question == null ? null : copy(original.question);
            result.solution = original.solution == null ? null : copy(original.solution);
            for (TLRPC.PollAnswer answer : original.answers) {
                TLRPC.TL_pollAnswer cloned = new TLRPC.TL_pollAnswer();
                cloned.text = copy(answer.text);
                cloned.option = answer.option == null ? null : answer.option.clone();
                result.answers.add(cloned);
            }
            return result;
        }
        boolean matchesFast(MessageObject message) {
            return message.messageOwner != null && fastSignature == sourceMarker(message);
        }

        // Drawing asks for the display mode repeatedly. Avoid TL serialization
        // there; asynchronous submission and edit notifications compare the full
        // serialized source version before accepting any result.
        private static long sourceMarker(MessageObject message) {
            TLRPC.Message owner = message.messageOwner;
            long hash = owner.edit_date;
            hash = 31 * hash + Objects.hashCode(owner.message);
            hash = 31 * hash + entityMarker(owner.entities);
            hash = 31 * hash + (message.hasExtendedMedia() ? Objects.hashCode(owner.media.description) : 0);
            hash = 31 * hash + System.identityHashCode(owner.rich_message);
            hash = 31 * hash + message.type;
            hash = 31 * hash + (owner.summarizedOpen ? 1 : 0);
            hash = 31 * hash + (owner.voiceTranscriptionOpen ? 1 : 0);
            hash = 31 * hash + (owner.voiceTranscriptionFinal ? 1 : 0);
            if (owner.summarizedOpen && owner.summaryText != null) return 31 * hash + textMarker(owner.summaryText);
            if (owner.voiceTranscriptionOpen && owner.voiceTranscriptionFinal && !TextUtils.isEmpty(owner.voiceTranscription)) return 31 * hash + Objects.hashCode(owner.voiceTranscription);
            if (message.isPoll()) {
                TLRPC.MessageMedia media = MessageObject.getMedia(message);
                if (!(media instanceof TLRPC.TL_messageMediaPoll)) return hash;
                TLRPC.TL_messageMediaPoll poll = (TLRPC.TL_messageMediaPoll) media;
                if (poll.poll == null) return hash;
                hash = 31 * hash + textMarker(poll.poll.question);
                for (TLRPC.PollAnswer answer : poll.poll.answers) {
                    hash = 31 * hash + textMarker(answer.text);
                    hash = 31 * hash + Arrays.hashCode(answer.option);
                }
                if (poll.results != null) {
                    hash = 31 * hash + Objects.hashCode(poll.results.solution);
                    hash = 31 * hash + entityMarker(poll.results.solution_entities);
                }
                return hash;
            }
            if (message.type == MessageObject.TYPE_ARTICLE) return 31 * hash + System.identityHashCode(owner.rich_message);
            hash = 31 * hash + Objects.hashCode(message.hasExtendedMedia() ? owner.media.description : owner.message);
            return 31 * hash + entityMarker(owner.entities);
        }

        private static long textMarker(TLRPC.TL_textWithEntities text) {
            return text == null ? 0 : 31L * Objects.hashCode(text.text) + entityMarker(text.entities);
        }

        private static long entityMarker(List<TLRPC.MessageEntity> entities) {
            if (entities == null) return 0;
            long hash = 1;
            for (TLRPC.MessageEntity entity : entities) {
                if (entity == null) { hash *= 31; continue; }
                hash = 31 * hash + entity.getClass().hashCode();
                hash = 31 * hash + entity.offset;
                hash = 31 * hash + entity.length;
                hash = 31 * hash + entity.flags;
                hash = 31 * hash + (entity.collapsed ? 1 : 0);
                hash = 31 * hash + Objects.hashCode(entity.url);
                hash = 31 * hash + Objects.hashCode(entity.language);
                if (entity instanceof TLRPC.TL_messageEntityCustomEmoji) hash = 31 * hash + ((TLRPC.TL_messageEntityCustomEmoji) entity).document_id;
                if (entity instanceof TLRPC.TL_messageEntityMentionName) hash = 31 * hash + ((TLRPC.TL_messageEntityMentionName) entity).user_id;
            }
            return hash;
        }
        boolean usable() {
            if (kind == RICH) return hasRich;
            return !texts.isEmpty() && texts.get(0) != null && !TextUtils.isEmpty(texts.get(0).text);
        }
    }

    private static final class Entry {
        final InlineTranslationState state = new InlineTranslationState();
        Snapshot source;
        String configuration;
        String toLanguage;
        String fromLanguage;
        long channelId;
        boolean languageException;
        WeakReference<MessageObject> model;
        List<TLRPC.TL_textWithEntities> result;
        TranslateController.PollText poll;
        TLGen_RichMessage rich;
        int requestId;
        Runnable timeout;
    }

    /** Resolves source payloads, independently of translated or unbuilt caption caches. */
    public static MessageObject resolveSource(MessageObject message, MessageObject.GroupedMessages group) {
        if (message == null || message.messageOwner == null) return null;
        if (group == null || message.messageOwner.summarizedOpen || message.messageOwner.voiceTranscriptionOpen || !TextUtils.isEmpty(originalBody(message))) return message;
        MessageObject carrier = null;
        for (MessageObject member : group.messages) {
            if (member == null || member.messageOwner == null || member.currentAccount != message.currentAccount || member.getDialogId() != message.getDialogId() || TextUtils.isEmpty(originalBody(member))) continue;
            if (carrier != null) return null;
            carrier = member;
        }
        return carrier;
    }

    public MessageObject resolve(MessageObject message, MessageObject.GroupedMessages group) {
        return resolveSource(message, group);
    }

    private static String originalBody(MessageObject message) {
        return message.hasExtendedMedia() ? message.messageOwner.media.description : message.messageOwner.message;
    }

    /** Exact source fingerprint for asynchronous consumers; never includes translated fields. */
    public static String sourceVersion(MessageObject message) {
        return message == null || message.messageOwner == null ? null : new Snapshot(message).sourceVersion;
    }

    /** Server-source identity shared by model aliases; local summary/transcription state is excluded. */
    public static String originalPayloadVersion(MessageObject message) {
        if (message == null || message.messageOwner == null) return null;
        TLRPC.Message owner = message.messageOwner;
        StringBuilder version = new StringBuilder().append(owner.edit_date).append(':').append(encoded(text(originalBody(message), owner.entities)));
        if (message.isPoll()) {
            TranslateController.PollText poll = Snapshot.copyPoll(message);
            if (poll != null) {
                version.append(":poll:").append(encoded(copy(poll.question)));
                for (TLRPC.PollAnswer answer : poll.answers) version.append(':').append(encoded(copy(answer.text))).append(':').append(Arrays.toString(answer.option));
                if (poll.solution != null) version.append(":solution:").append(encoded(copy(poll.solution)));
            }
        }
        if (owner.rich_message != null) version.append(":rich:").append(encoded(owner.rich_message));
        return version.toString();
    }

    /** Original text for language detection, including the active summary/transcription/poll. */
    public static String sourceText(MessageObject message) {
        if (message == null || message.messageOwner == null) return null;
        Snapshot source = new Snapshot(message);
        if (source.kind == RICH) return message.messageOwner.message;
        StringBuilder result = new StringBuilder();
        for (TLRPC.TL_textWithEntities item : source.texts) {
            if (item == null || TextUtils.isEmpty(item.text)) continue;
            if (result.length() > 0) result.append('\n');
            result.append(item.text);
        }
        return result.toString();
    }

    public static boolean canCopyTranslationPayload(MessageObject source, MessageObject target) {
        if (source == null || target == null || source.messageOwner == null || target.messageOwner == null
                || source.currentAccount != target.currentAccount || source.getDialogId() != target.getDialogId()
                || source.getId() != target.getId() || !Objects.equals(originalPayloadVersion(source), originalPayloadVersion(target))) return false;
        TLRPC.Message from = source.messageOwner, to = target.messageOwner;
        if (to.summaryText != null && (from.summaryText == null || !Objects.equals(encoded(from.summaryText), encoded(to.summaryText)))) return false;
        if (!TextUtils.isEmpty(to.voiceTranscription) && (!TextUtils.equals(from.voiceTranscription, to.voiceTranscription)
                || from.voiceTranscriptionFinal != to.voiceTranscriptionFinal
                || from.voiceTranscriptionId != 0 && to.voiceTranscriptionId != 0 && from.voiceTranscriptionId != to.voiceTranscriptionId)) return false;
        return true;
    }

    public synchronized long getLifecycleGeneration() {
        return lifecycleGeneration;
    }

    public synchronized boolean canTranslate(MessageObject message, MessageObject.GroupedMessages group) {
        message = resolve(message, group);
        if (!valid(message) || message.isEphemeral() || message.isRestrictedMessage || message.isAnimatedEmoji() || message.isDice()) return false;
        // A restore action remains available even when the source-language filter changes.
        int mode = getDisplayMode(message);
        if (mode == TRANSLATED || mode == FOLLOW && message.translated || isLoading(message)) return true;
        Snapshot source = new Snapshot(message);
        if (!source.usable() || source.kind == RICH && !(TranslatorUtils.getCurrentTranslator() instanceof TelegramTranslator)) return false;
        if (source.kind == BODY && Emoji.fullyConsistsOfEmojis(source.texts.get(0).text)) return false;
        return languageAllowed(TranslatorUtils.getDetectedLanguage(message), languageException(message));
    }

    public synchronized boolean showsTranslation(MessageObject message, MessageObject.GroupedMessages group) {
        message = resolve(message, group);
        if (message == null) return false;
        int mode = getDisplayMode(message);
        return mode == TRANSLATED || mode == FOLLOW && message.translated || isLoading(message);
    }

    public synchronized void toggle(MessageObject message, MessageObject.GroupedMessages group) {
        message = resolve(message, group);
        if (!valid(message)) return;
        if (isLoading(message)) return;
        if (showsTranslation(message, null)) showOriginal(message); else translate(message);
    }

    public synchronized void showOriginal(MessageObject message) {
        if (!valid(message)) return;
        Key key = new Key(message);
        Entry entry = entries.computeIfAbsent(key, ignored -> new Entry());
        cancel(entry);
        entry.state.showOriginal();
        entry.source = new Snapshot(message);
        entry.configuration = configuration();
        entry.model = new WeakReference<>(message);
        entry.channelId = message.messageOwner.peer_id == null ? 0 : message.messageOwner.peer_id.channel_id;
        pruneEntries();
        changed(message);
    }

    public synchronized void translate(MessageObject message) {
        if (!canTranslate(message, null)) return;
        Snapshot source = new Snapshot(message);
        Key key = new Key(message);
        Entry entry = entries.computeIfAbsent(key, ignored -> new Entry());
        final String config = configuration();
        final String version = source.sourceVersion + '/' + config;
        if (entry.state.loading && Objects.equals(entry.state.version, version)) return;
        cancel(entry);
        long token = entry.state.begin(version);
        entry.source = source;
        entry.configuration = config;
        entry.toLanguage = TranslatorUtils.getResolvedTargetLanguageCode();
        entry.languageException = languageException(message);
        entry.model = new WeakReference<>(message);
        entry.channelId = message.messageOwner.peer_id == null ? 0 : message.messageOwner.peer_id.channel_id;
        entry.result = null;
        entry.poll = null;
        entry.rich = null;
        pruneEntries();
        final BaseTranslator provider = TranslatorUtils.getCurrentTranslator();
        entry.timeout = () -> finish(key, entry, token, version, null, null);
        AndroidUtilities.runOnUIThread(entry.timeout, TIMEOUT_MS);
        changed(message);
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.messageTranslating, message);
        String detect = source.texts.isEmpty() ? null : source.texts.get(0).text;
        if (TextUtils.isEmpty(detect) || !LanguageDetector.hasSupport()) {
            request(key, entry, token, version, provider, "auto");
        } else {
            LanguageDetector.detectLanguage(detect,
                lang -> AndroidUtilities.runOnUIThread(() -> request(key, entry, token, version, provider, lang)),
                error -> AndroidUtilities.runOnUIThread(() -> request(key, entry, token, version, provider, "auto")));
        }
    }

    private synchronized void request(Key key, Entry entry, long token, String version, BaseTranslator provider, String language) {
        if (!current(key, entry, token, version)) return;
        entry.fromLanguage = TextUtils.isEmpty(language) || TranslateController.UNKNOWN_LANGUAGE.equals(language) ? "auto" : language;
        if (!languageAllowed(entry.fromLanguage, entry.languageException) || !provider.isLanguageSupported(entry.toLanguage)) {
            finish(key, entry, token, version, null, null);
            return;
        }
        if (entry.source.kind == RICH) {
            if (!(provider instanceof TelegramTranslator)) {
                finish(key, entry, token, version, null, null);
                return;
            }
            TLMethod_messages_translateRichMessage req = new TLMethod_messages_translateRichMessage();
            req.flags |= 1;
            req.peer = MessagesController.getInstance(account).getInputPeer(key.dialog);
            req.id.add(key.id);
            req.to_lang = TranslateController.normalizeLanguage(entry.toLanguage);
            entry.requestId = ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
                TLGen_RichMessage rich = response instanceof TLGen_messages_TranslatedRichMessage && !((TLGen_messages_TranslatedRichMessage) response).result.isEmpty()
                    ? ((TLGen_messages_TranslatedRichMessage) response).result.get(0) : null;
                finish(key, entry, token, version, null, rich);
            }));
        } else if (provider instanceof HttpTranslator) {
            FormattedTranslation.translate(account, key.dialog, 1, entry.source.texts, entry.fromLanguage, entry.toLanguage, (HttpTranslator) provider, true,
                (results, error) -> finish(key, entry, token, version, error == null ? results : null, null));
        } else {
            TLMethod_messages_translateText req = new TLMethod_messages_translateText();
            req.flags |= 2;
            req.text = entry.source.texts;
            req.to_lang = TranslateController.normalizeLanguage(entry.toLanguage);
            entry.requestId = ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() ->
                finish(key, entry, token, version, response instanceof TLGen_messages_TranslatedText ? ((TLGen_messages_TranslatedText) response).result : null, null)));
        }
    }

    private synchronized void finish(Key key, Entry entry, long token, String version, List<? extends TLRPC.TL_textWithEntities> result, TLGen_RichMessage rich) {
        if (!current(key, entry, token, version)) return;
        cancel(entry);
        boolean success = rich != null && rich.blocks != null && !rich.blocks.isEmpty();
        if (entry.source.kind != RICH && result != null && result.size() == entry.source.texts.size()) {
            ArrayList<TLRPC.TL_textWithEntities> clean = new ArrayList<>();
            success = true;
            for (int i = 0; i < result.size(); ++i) {
                TLRPC.TL_textWithEntities received = result.get(i);
                if (received == null || !TextUtils.isEmpty(entry.source.texts.get(i).text) && TextUtils.isEmpty(received.text)) { success = false; break; }
                TLRPC.TL_textWithEntities translated = TranslateAlert2.preprocess(entry.source.texts.get(i), copy(received));
                if (translated == null || TextUtils.isEmpty(translated.text) || !hasValidEntities(translated)) {
                    success = false;
                    break;
                }
                clean.add(translated);
            }
            if (success) entry.result = clean;
        }
        if (success) {
            entry.rich = rich;
            if (entry.source.kind == POLL) {
                TranslateController.PollText poll = new TranslateController.PollText();
                int index = 0;
                poll.question = entry.result.get(index++);
                for (TLRPC.PollAnswer source : entry.source.poll.answers) {
                    TLRPC.TL_pollAnswer answer = new TLRPC.TL_pollAnswer();
                    answer.option = source.option == null ? null : source.option.clone();
                    answer.text = entry.result.get(index++);
                    poll.answers.add(answer);
                }
                if (entry.source.poll.solution != null) poll.solution = entry.result.get(index);
                entry.poll = poll;
            }
            entry.state.complete(token, version);
        } else {
            entry.state.fail(token, version);
            // A failed manual request must not reveal an unrelated automatic result.
            entry.state.showOriginal();
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.showBulletin, Bulletin.TYPE_ERROR,
                LocaleController.getString(R.string.TranslationFailedAlert2));
        }
        MessageObject model = entry.model.get();
        if (model != null) changed(model);
    }

    private boolean valid(MessageObject message) {
        return message != null && message.currentAccount == account && message.messageOwner != null && message.getId() > 0 &&
            !message.deleted && message.contentType == ChatItemType.MESSAGE;
    }

    private Entry entry(MessageObject message) {
        return entry(message, false);
    }

    private Entry entry(MessageObject message, boolean verifySnapshot) {
        if (!valid(message)) return null;
        Entry entry = entries.get(new Key(message));
        if (entry == null) return null;
        // Display-only aliases may not yet carry locally generated summaries or transcripts.
        // They must not replace the model whose active source owns an in-flight request.
        MessageObject authoritative = entry.model == null ? null : entry.model.get();
        if (!verifySnapshot && authoritative != null && authoritative != message && valid(authoritative)
                && entry.source != null && Objects.equals(entry.source.originalVersion, originalPayloadVersion(message))
                && canCopyTranslationPayload(authoritative, message)) {
            message = authoritative;
        }
        String config = configuration();
        boolean configurationChanged = !Objects.equals(config, entry.configuration);
        Snapshot latest = entry.source != null && (verifySnapshot || !entry.source.matchesFast(message)) ? new Snapshot(message) : entry.source;
        boolean originalChanged = entry.source != null && !Objects.equals(entry.source.originalVersion, latest.originalVersion);
        boolean sourceChanged = entry.source != null && (!Objects.equals(entry.source.sourceVersion, latest.sourceVersion) || originalChanged);
        if (entry.source != null && (sourceChanged || configurationChanged)) {
            boolean sameKind = entry.source.kind == latest.kind;
            boolean wasOriginal = entry.state.mode == ORIGINAL;
            boolean wasTranslated = entry.state.mode == TRANSLATED;
            boolean wasLoading = entry.state.loading;
            cancel(entry);
            entry.state.invalidate();
            if (sourceChanged) {
                message.messageOwner.originalLanguage = null;
                // Server edits establish a new message choice. Local presentation changes
                // must preserve an explicit original-text choice.
                entry.state.mode = !originalChanged && wasOriginal ? ORIGINAL : FOLLOW;
                clearTranslation(message, entry.source.kind);
                if (!sameKind) clearTranslation(message, latest.kind);
            } else if (wasTranslated || wasLoading) {
                entry.state.showOriginal();
                clearTranslation(message, entry.source.kind);
                if (!sameKind) clearTranslation(message, latest.kind);
            }
            entry.configuration = config;
            entry.result = null; entry.poll = null; entry.rich = null;
        }
        entry.source = latest;
        entry.model = new WeakReference<>(message);
        return entry;
    }

    private boolean current(Key key, Entry entry, long token, String version) {
        if (entries.get(key) != entry || !entry.state.isCurrent(token, version)) return false;
        MessageObject model = entry.model == null ? null : entry.model.get();
        if (model != null) {
            if (!valid(model) || !key.equals(new Key(model))) {
                cancel(entry);
                entry.state.invalidate();
                return false;
            }
            entry(model, true);
        }
        else if (!Objects.equals(entry.configuration, configuration())) {
            cancel(entry);
            entry.state.invalidate();
            if (entry.state.mode != ORIGINAL) entry.state.showOriginal();
            return false;
        }
        return entry.state.isCurrent(token, version);
    }

    public synchronized int getDisplayMode(MessageObject message) {
        Entry entry = entry(message);
        return entry == null ? FOLLOW : entry.state.loading ? ORIGINAL : entry.state.mode;
    }

    public synchronized boolean isLoading(MessageObject message) {
        Entry entry = entry(message);
        return entry != null && entry.state.loading;
    }

    /** Hydrates all model instances from the same immutable result objects. */
    public synchronized boolean applyTo(MessageObject message) {
        Entry entry = entry(message);
        if (entry == null || entry.state.mode != TRANSLATED || entry.source == null) return false;
        TLRPC.Message owner = message.messageOwner;
        boolean changed;
        if (entry.source.kind == SUMMARY) {
            changed = owner.translatedSummaryText != entry.result.get(0);
            owner.translatedSummaryText = entry.result.get(0);
            owner.translatedSummaryLanguage = entry.toLanguage;
        } else {
            changed = !Objects.equals(owner.translatedToLanguage, entry.toLanguage);
            owner.translatedToLanguage = entry.toLanguage;
            switch (entry.source.kind) {
                case VOICE: changed |= owner.translatedVoiceTranscription != entry.result.get(0); owner.translatedVoiceTranscription = entry.result.get(0); break;
                case POLL: changed |= owner.translatedPoll != entry.poll; owner.translatedPoll = entry.poll; break;
                case RICH: changed |= owner.translatedRichMessage != entry.rich; owner.translatedRichMessage = entry.rich; break;
                default: changed |= owner.translatedText != entry.result.get(0); owner.translatedText = entry.result.get(0); break;
            }
        }
        return changed;
    }

    private static String configuration() {
        return TranslatorUtils.getCurrentTranslator().getClass().getName() + '/' + TranslatorUtils.getResolvedTargetLanguageCode();
    }

    private boolean languageException(MessageObject message) {
        if (message.messageOwner.fwd_from != null) return true;
        TLGen_Chat chat = MessagesController.getInstance(account).getChat(-message.getDialogId());
        return chat != null && (chat.has_link || ChatObject.isPublic(chat));
    }

    private boolean languageAllowed(String language, boolean exception) {
        String family = TranslatorUtils.primaryLanguageOf(language);
        if (family != null && family.equals(TranslatorUtils.primaryLanguageOf(TranslatorUtils.getResolvedTargetLanguageCode()))) return false;
        return MessagesController.getInstance(account).getTranslateController().isContextTranslateEnabled() &&
            !TranslatorUtils.isRestrictedLanguage(language) || exception && ("uk".equals(family) || "ru".equals(family));
    }

    private void changed(MessageObject message) {
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.messageTranslated, message);
    }

    private void cancel(Entry entry) {
        if (entry.timeout != null) AndroidUtilities.cancelRunOnUIThread(entry.timeout);
        entry.timeout = null;
        if (entry.requestId != 0) ConnectionsManager.getInstance(account).cancelRequest(entry.requestId, true);
        entry.requestId = 0;
        // HTTP jobs share the chat queue; generation guards cancel only this consumer.
    }

    private void pruneEntries() {
        if (entries.size() <= MAX_STORED_MESSAGES) return;
        Iterator<Map.Entry<Key, Entry>> iterator = entries.entrySet().iterator();
        while (entries.size() > MAX_STORED_MESSAGES && iterator.hasNext()) {
            Entry candidate = iterator.next().getValue();
            // Explicit choices remain authoritative until deletion or account cleanup.
            if (!candidate.state.loading && candidate.state.mode == FOLLOW) {
                cancel(candidate);
                candidate.state.invalidate();
                iterator.remove();
            }
        }
    }

    public synchronized void cleanup() {
        ++lifecycleGeneration;
        for (Entry entry : entries.values()) { cancel(entry); entry.state.invalidate(); }
        entries.clear();
    }

    private static void clearTranslation(MessageObject message, int kind) {
        TLRPC.Message owner = message.messageOwner;
        switch (kind) {
            case SUMMARY:
                owner.translatedSummaryText = null;
                owner.translatedSummaryLanguage = null;
                break;
            case VOICE: owner.translatedVoiceTranscription = null; break;
            case POLL: owner.translatedPoll = null; break;
            case RICH: owner.translatedRichMessage = null; break;
            default: owner.translatedText = null; break;
        }
        owner.translatedToLanguage = null;
    }

    private static boolean hasValidEntities(TLRPC.TL_textWithEntities text) {
        if (text == null || text.text == null || text.entities == null) return false;
        for (TLRPC.MessageEntity entity : text.entities) {
            if (entity == null || entity.offset < 0 || entity.length <= 0 || entity.offset > text.text.length() - entity.length) return false;
        }
        return true;
    }

    public static void onConfigurationChanged() {
        AndroidUtilities.runOnUIThread(() -> {
            InlineTranslationController[] currentInstances;
            synchronized (InlineTranslationController.class) {
                currentInstances = instances.clone();
            }
            for (InlineTranslationController controller : currentInstances) {
                if (controller != null) controller.configurationChanged();
            }
        });
    }

    private synchronized void configurationChanged() {
        String current = configuration();
        for (Entry entry : new ArrayList<>(entries.values())) {
            if (Objects.equals(entry.configuration, current)) continue;
            MessageObject model = entry.model == null ? null : entry.model.get();
            if (model == null) {
                boolean needsRetry = entry.state.mode == TRANSLATED || entry.state.loading;
                cancel(entry);
                entry.state.invalidate();
                if (needsRetry) entry.state.showOriginal();
                entry.configuration = current;
                entry.result = null;
                entry.poll = null;
                entry.rich = null;
            } else {
                entry(model);
                changed(model);
            }
        }
    }

    @Override public synchronized void didReceivedNotification(int id, int currentAccount, Object... args) {
        if (currentAccount != account) return;
        if (id == NotificationCenter.messagesDeleted) {
            @SuppressWarnings("unchecked") ArrayList<Integer> ids = (ArrayList<Integer>) args[0];
            long channelId = ((Number) args[1]).longValue();
            if (args.length > 2 && Boolean.TRUE.equals(args[2])) return;
            entries.entrySet().removeIf(item -> {
                boolean remove = item.getValue().channelId == channelId && ids.contains(item.getKey().id);
                if (remove) { cancel(item.getValue()); item.getValue().state.invalidate(); }
                return remove;
            });
        } else if (id == NotificationCenter.replaceMessagesObjects) {
            @SuppressWarnings("unchecked") ArrayList<MessageObject> messages = (ArrayList<MessageObject>) args[1];
            for (MessageObject message : messages) entry(message, true);
        } else if (id == NotificationCenter.appDidLogout) {
            cleanup();
        }
    }

    private static String encoded(TLObject object) {
        SerializedData data = new SerializedData();
        object.serializeToStream(data);
        byte[] bytes = data.toByteArray();
        data.cleanup();
        return android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP);
    }

    private static TLRPC.TL_textWithEntities text(String text, ArrayList<TLRPC.MessageEntity> entities) {
        TLRPC.TL_textWithEntities source = new TLRPC.TL_textWithEntities();
        source.text = text == null ? "" : text;
        if (entities != null) source.entities.addAll(entities);
        return copy(source);
    }

    private static TLRPC.TL_textWithEntities copy(TLRPC.TL_textWithEntities source) {
        if (source == null) return text("", null);
        TLRPC.TL_textWithEntities result = new TLRPC.TL_textWithEntities();
        result.text = source.text == null ? "" : source.text;
        for (TLRPC.MessageEntity entity : source.entities) {
            if (entity == null || entity.offset < 0 || entity.length <= 0 || entity.offset > result.text.length() - entity.length) continue;
            // Never retain mutable entity objects belonging to the server message.
            SerializedData out = new SerializedData();
            entity.serializeToStream(out);
            SerializedData in = new SerializedData(out.toByteArray());
            TLRPC.MessageEntity clone = TLRPC.MessageEntity.TLdeserialize(in, in.readInt32(true), true);
            in.cleanup(); out.cleanup();
            if (clone != null) result.entities.add(clone);
        }
        return result;
    }
}
