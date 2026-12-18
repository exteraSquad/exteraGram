package org.telegram.tgnet.tl;

import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.SerializedData;

public final class TL_iv {
    public static final class RichMessage extends TLObject {
        public String text;
        public java.util.ArrayList<Object> blocks = new java.util.ArrayList<>();
        @Override public void serializeToStream(SerializedData stream) { stream.writeString(text); }
    }
}
