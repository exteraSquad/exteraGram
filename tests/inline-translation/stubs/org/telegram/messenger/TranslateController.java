package org.telegram.messenger;

import java.util.ArrayList;
import org.telegram.tgnet.TLRPC;

public final class TranslateController {
    public static final String UNKNOWN_LANGUAGE = "und";
    public boolean enabled = true;
    public boolean isContextTranslateEnabled() { return enabled; }
    public static String normalizeLanguage(String language) { return language; }
    public static final class PollText {
        public TLRPC.TL_textWithEntities question, solution;
        public ArrayList<TLRPC.PollAnswer> answers = new ArrayList<>();
        public static PollText fromMessage(MessageObject message) {
            if (!(message.messageOwner.media instanceof TLRPC.TL_messageMediaPoll)) return null;
            TLRPC.TL_messageMediaPoll media = (TLRPC.TL_messageMediaPoll) message.messageOwner.media;
            PollText result = new PollText(); result.question = media.poll.question; result.answers = media.poll.answers;
            if (media.results != null && media.results.solution != null) { result.solution = new TLRPC.TL_textWithEntities(); result.solution.text = media.results.solution; result.solution.entities = media.results.solution_entities; }
            return result;
        }
    }
}
