package dev.jebol.ios;

import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class NativeTls {

    static final int VERIFY = 1;
    static final int READY = 2;
    static final int FAILED = 3;
    static final int ACCEPTED = 4;
    static final int FAILED_TO_SHAKE_HANDS = 2;
    static final int UNUSABLE_IDENTITY = -1_000_000;

    private static final int LONGEST_FAILURE_TEXT = 256;

    record Event(int kind, int id, int other, int code) {
    }

    record Opened(int id, int descriptor) {
    }

    private NativeTls() {
    }

    static boolean isAvailable() {
        return jebol_tls_available() == 1;
    }

    static int eventsDescriptor() {
        return jebol_tls_events_descriptor();
    }

    static Optional<Event> nextEvent() {
        int[] numbers = new int[4];
        return jebol_tls_next_event(Address.ofData(numbers)) == 1
                ? Optional.of(new Event(numbers[0], numbers[1], numbers[2], numbers[3]))
                : Optional.empty();
    }

    static Opened connect(byte[] ipv4, int port, String hostName) {
        byte[] host = hostName.getBytes(StandardCharsets.US_ASCII);
        int[] descriptor = new int[1];
        int id = jebol_tls_connect(Address.ofData(ipv4), port, Address.ofData(atLeastOneByte(host)), host.length,
                Address.ofData(descriptor));
        return new Opened(id, descriptor[0]);
    }

    static int listen(byte[] ipv4, int port, byte[] pkcs12, String password, List<byte[]> intermediates) {
        byte[] secret = password.getBytes(StandardCharsets.UTF_8);
        int[] lengths = lengthsOf(intermediates);
        byte[] joined = join(intermediates);
        return jebol_tls_listen(Address.ofData(ipv4), port, Address.ofData(pkcs12), pkcs12.length,
                Address.ofData(secret), secret.length, intermediates.size(),
                Address.ofData(atLeastOneNumber(lengths)), Address.ofData(atLeastOneByte(joined)));
    }

    static int listenerPort(int id) {
        return jebol_tls_listener_port(id);
    }

    static List<byte[]> readChain(int id) {
        List<byte[]> chain = new ArrayList<>();
        int count = jebol_tls_chain_count(id);
        for (int at = 0; at < count; at++) {
            int length = jebol_tls_chain_length(id, at);
            if (length < 0) {
                break;
            }
            byte[] der = new byte[length];
            if (jebol_tls_chain_copy(id, at, Address.ofData(atLeastOneByte(der)), length) != length) {
                break;
            }
            chain.add(der);
        }
        return chain;
    }

    static void answer(int id, boolean trusted) {
        jebol_tls_answer(id, trusted ? 1 : 0);
    }

    static String readFailure(int id) {
        byte[] text = new byte[LONGEST_FAILURE_TEXT];
        int length = jebol_tls_failure_text(id, Address.ofData(text), text.length);
        return new String(text, 0, Math.max(0, length), StandardCharsets.UTF_8);
    }

    static int[] readEnds(int id) {
        int[] ends = new int[4];
        jebol_tls_ends(id, Address.ofData(ends));
        return ends;
    }

    static void close(int id) {
        jebol_tls_close(id);
    }

    static boolean systemTrusts(List<byte[]> chain) {
        if (chain.isEmpty()) {
            return false;
        }
        int[] lengths = lengthsOf(chain);
        byte[] joined = join(chain);
        return jebol_tls_system_trusts(chain.size(), Address.ofData(lengths), Address.ofData(atLeastOneByte(joined)))
                == 1;
    }

    private static int[] lengthsOf(List<byte[]> each) {
        int[] lengths = new int[each.size()];
        for (int at = 0; at < lengths.length; at++) {
            lengths[at] = each.get(at).length;
        }
        return lengths;
    }

    private static byte[] join(List<byte[]> each) {
        int total = 0;
        for (byte[] one : each) {
            total += one.length;
        }
        byte[] joined = new byte[total];
        int at = 0;
        for (byte[] one : each) {
            System.arraycopy(one, 0, joined, at, one.length);
            at += one.length;
        }
        return joined;
    }

    private static byte[] atLeastOneByte(byte[] octets) {
        return octets.length == 0 ? new byte[1] : octets;
    }

    private static int[] atLeastOneNumber(int[] numbers) {
        return numbers.length == 0 ? new int[1] : numbers;
    }

    @Import(name = "jebol_tls_available")
    @Include("jebol_tls.h")
    private static native int jebol_tls_available();

    @Import(name = "jebol_tls_events_descriptor")
    @Include("jebol_tls.h")
    private static native int jebol_tls_events_descriptor();

    @Import(name = "jebol_tls_next_event")
    @Include("jebol_tls.h")
    private static native int jebol_tls_next_event(Address fourNumbers);

    @Import(name = "jebol_tls_connect")
    @Include("jebol_tls.h")
    private static native int jebol_tls_connect(Address ipv4, int port, Address host, int hostLength,
                                                Address descriptor);

    @Import(name = "jebol_tls_listen")
    @Include("jebol_tls.h")
    private static native int jebol_tls_listen(Address ipv4, int port, Address pkcs12, int pkcs12Length,
                                               Address password, int passwordLength, int intermediates,
                                               Address lengths, Address encoded);

    @Import(name = "jebol_tls_listener_port")
    @Include("jebol_tls.h")
    private static native int jebol_tls_listener_port(int id);

    @Import(name = "jebol_tls_chain_count")
    @Include("jebol_tls.h")
    private static native int jebol_tls_chain_count(int id);

    @Import(name = "jebol_tls_chain_length")
    @Include("jebol_tls.h")
    private static native int jebol_tls_chain_length(int id, int at);

    @Import(name = "jebol_tls_chain_copy")
    @Include("jebol_tls.h")
    private static native int jebol_tls_chain_copy(int id, int at, Address out, int capacity);

    @Import(name = "jebol_tls_answer")
    @Include("jebol_tls.h")
    private static native void jebol_tls_answer(int id, int trusted);

    @Import(name = "jebol_tls_failure_text")
    @Include("jebol_tls.h")
    private static native int jebol_tls_failure_text(int id, Address out, int capacity);

    @Import(name = "jebol_tls_ends")
    @Include("jebol_tls.h")
    private static native int jebol_tls_ends(int id, Address fourNumbers);

    @Import(name = "jebol_tls_close")
    @Include("jebol_tls.h")
    private static native void jebol_tls_close(int id);

    @Import(name = "jebol_tls_system_trusts")
    @Include("jebol_tls.h")
    private static native int jebol_tls_system_trusts(int count, Address lengths, Address encoded);
}
