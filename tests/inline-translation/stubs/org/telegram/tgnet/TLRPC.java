package org.telegram.tgnet;

import java.util.ArrayList;
import org.telegram.messenger.TranslateController;
import org.telegram.tgnet.tl.TL_iv;

public final class TLRPC {
    public static class Message extends TLObject {
        public int id, edit_date;
        public long voiceTranscriptionId;
        public String message, voiceTranscription, translatedToLanguage, translatedSummaryLanguage, originalLanguage;
        public boolean summarizedOpen, voiceTranscriptionOpen, voiceTranscriptionFinal;
        public ArrayList<MessageEntity> entities = new ArrayList<>();
        public MessageMedia media;
        public Object fwd_from;
        public Peer peer_id = new Peer();
        public TL_textWithEntities summaryText, translatedText, translatedSummaryText, translatedVoiceTranscription;
        public TranslateController.PollText translatedPoll;
        public TL_iv.RichMessage rich_message, translatedRichMessage;
    }
    public static class Peer { public long channel_id; }
    public static class Chat { public boolean has_link, publicChat; }
    public static class InputPeer {}
    public static class MessageMedia { public String description; }
    public static class TL_messageMediaPoll extends MessageMedia { public Poll poll = new Poll(); public PollResults results = new PollResults(); }
    public static class Poll { public TL_textWithEntities question = new TL_textWithEntities(); public ArrayList<PollAnswer> answers = new ArrayList<>(); }
    public static class PollResults { public String solution; public ArrayList<MessageEntity> solution_entities = new ArrayList<>(); }
    public static class PollAnswer { public TL_textWithEntities text = new TL_textWithEntities(); public byte[] option; }
    public static class TL_pollAnswer extends PollAnswer {}
    public static class TL_textWithEntities extends TLObject {
        public String text;
        public ArrayList<MessageEntity> entities = new ArrayList<>();
        @Override public void serializeToStream(SerializedData stream) { stream.writeString(text); stream.writeInt32(entities.size()); for (MessageEntity entity : entities) entity.serializeToStream(stream); }
    }
    public static class MessageEntity extends TLObject {
        public int offset, length, flags;
        public boolean collapsed;
        public String url, language;
        @Override public void serializeToStream(SerializedData stream) { stream.writeInt32(1); stream.writeInt32(offset); stream.writeInt32(length); stream.writeString(url); stream.writeString(language); }
        public static MessageEntity TLdeserialize(SerializedData stream, int constructor, boolean exception) { MessageEntity entity = new MessageEntity(); entity.offset = stream.readInt32(true); entity.length = stream.readInt32(true); entity.url = stream.readString(); entity.language = stream.readString(); return entity; }
    }
    public static class TL_messageEntityCustomEmoji extends MessageEntity { public long document_id; public Object document; }
    public static class TL_messageEntityMentionName extends MessageEntity { public long user_id; }
    public static class TL_messages_translateRichMessage extends TLObject { public int flags; public InputPeer peer; public ArrayList<Integer> id = new ArrayList<>(); public String to_lang; }
    public static class TL_messages_translatedRichMessage extends TLObject { public ArrayList<TL_iv.RichMessage> result = new ArrayList<>(); }
    public static class TL_messages_translateText extends TLObject { public int flags; public ArrayList<TL_textWithEntities> text = new ArrayList<>(); public String to_lang; }
    public static class TL_messages_translateResult extends TLObject { public ArrayList<TL_textWithEntities> result = new ArrayList<>(); }
    public static class TL_error extends TLObject { public String text; }
}
