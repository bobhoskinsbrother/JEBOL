package org.jebol.debug.dap;

import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.Consumer;

public final class PrintedText extends OutputStream {

    private final Consumer<String> shown;
    private final CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE);
    private byte[] unfinished = new byte[0];

    private PrintedText(Consumer<String> shown) {
        this.shown = shown;
    }

    public static PrintStream showTo(Consumer<String> shown) {
        return new PrintStream(new PrintedText(shown), true, StandardCharsets.UTF_8);
    }

    @Override
    public void write(int octet) {
        write(new byte[]{(byte) octet}, 0, 1);
    }

    @Override
    public synchronized void write(byte[] octets, int from, int length) {
        byte[] joined = Arrays.copyOf(unfinished, unfinished.length + length);
        System.arraycopy(octets, from, joined, unfinished.length, length);
        ByteBuffer arrived = ByteBuffer.wrap(joined);
        CharBuffer text = CharBuffer.allocate(joined.length + 1);
        decoder.decode(arrived, text, false);
        unfinished = new byte[arrived.remaining()];
        arrived.get(unfinished);
        String finished = new String(text.array(), 0, text.position());
        if (!finished.isEmpty()) {
            shown.accept(finished);
        }
    }
}
