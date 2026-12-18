package com.exteragram.messenger.translator;

import java.util.List;
import org.telegram.tgnet.TLRPC;
import com.exteragram.messenger.translator.core.HttpTranslator;

public final class FormattedTranslation {
    public interface Callback { void onResult(List<? extends TLRPC.TL_textWithEntities> result, Object error); }
    public static List<TLRPC.TL_textWithEntities> sources;
    public static Callback callback;
    public static int account, purpose;
    public static long dialog;
    public static void translate(int currentAccount, long dialogId, int requestPurpose, List<TLRPC.TL_textWithEntities> texts, String from, String to, HttpTranslator translator, boolean priority, Callback done) { account = currentAccount; dialog = dialogId; purpose = requestPurpose; sources = texts; callback = done; }
}
