package dev.jebol.ios;

import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

final class DescriptorOutput extends OutputStream {

    private static final int STANDARD_OUTPUT = 1;
    private static final int STANDARD_ERROR = 2;

    private final int descriptor;

    private DescriptorOutput(int descriptor) {
        this.descriptor = descriptor;
    }

    static void replaceConsoleStreams() {
        System.setOut(printingTo(STANDARD_OUTPUT));
        System.setErr(printingTo(STANDARD_ERROR));
    }

    private static PrintStream printingTo(int descriptor) {
        return new PrintStream(new DescriptorOutput(descriptor), true, StandardCharsets.UTF_8);
    }

    @Override
    public void write(int octet) throws IOException {
        write(new byte[] {(byte) octet}, 0, 1);
    }

    @Override
    public void write(byte[] octets, int offset, int count) throws IOException {
        if (count == 0) {
            return;
        }
        if (jebol_write(descriptor, Address.ofData(octets).add(offset), count) != count) {
            throw new IOException("cannot write to descriptor " + descriptor);
        }
    }

    @Import(name = "jebol_write")
    @Include("jebol_native.h")
    private static native int jebol_write(int descriptor, Address octets, int count);
}
