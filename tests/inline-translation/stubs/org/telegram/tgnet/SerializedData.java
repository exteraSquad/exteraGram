package org.telegram.tgnet;

import java.io.*;

public final class SerializedData {
    private final ByteArrayOutputStream bytes;
    private final DataOutputStream output;
    private final DataInputStream input;
    public SerializedData() { bytes = new ByteArrayOutputStream(); output = new DataOutputStream(bytes); input = null; }
    public SerializedData(byte[] source) { bytes = null; output = null; input = new DataInputStream(new ByteArrayInputStream(source)); }
    public void writeInt32(int value) { try { output.writeInt(value); } catch (IOException e) { throw new RuntimeException(e); } }
    public void writeString(String value) { try { output.writeUTF(value == null ? "" : value); } catch (IOException e) { throw new RuntimeException(e); } }
    public int readInt32(boolean exception) { try { return input.readInt(); } catch (IOException e) { throw new RuntimeException(e); } }
    public String readString() { try { return input.readUTF(); } catch (IOException e) { throw new RuntimeException(e); } }
    public byte[] toByteArray() { return bytes.toByteArray(); }
    public void cleanup() {}
}
