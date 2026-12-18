package org.jebol.ios;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;

final class MidiHub {

    private final Map<Integer, ByteArrayOutputStream> arrived = new HashMap<>();
    private int lastConnection;

    int startConnection() {
        lastConnection = lastConnection == Integer.MAX_VALUE ? 1 : lastConnection + 1;
        arrived.put(lastConnection, new ByteArrayOutputStream());
        return lastConnection;
    }

    boolean endConnection(int connection) {
        return arrived.remove(connection) != null;
    }

    void endEveryConnection() {
        arrived.clear();
    }

    byte[] takeArrived(int connection) {
        ByteArrayOutputStream held = arrived.get(connection);
        if (held == null) {
            return new byte[0];
        }
        byte[] taken = held.toByteArray();
        held.reset();
        return taken;
    }

    void collect(String heard) {
        String[] fields = heard.split(" ", 2);
        try {
            ByteArrayOutputStream held = arrived.get(Integer.parseInt(fields[0]));
            if (held != null && fields.length == 2) {
                byte[] octets = Hexadecimal.parse(fields[1]);
                held.write(octets, 0, octets.length);
            }
        } catch (IllegalArgumentException malformed) {
            return;
        }
    }

    static final class Hexadecimal {

        private static final String DIGITS = "0123456789abcdef";

        private Hexadecimal() {
        }

        static String spell(byte[] octets) {
            StringBuilder spelt = new StringBuilder(octets.length * 2);
            for (byte octet : octets) {
                spelt.append(DIGITS.charAt((octet >> 4) & 0xF)).append(DIGITS.charAt(octet & 0xF));
            }
            return spelt.toString();
        }

        static byte[] parse(String spelt) {
            if (spelt.length() % 2 != 0) {
                throw new IllegalArgumentException("an odd number of digits: " + spelt);
            }
            byte[] octets = new byte[spelt.length() / 2];
            for (int at = 0; at < octets.length; at++) {
                octets[at] = (byte) (digitAt(spelt, at * 2) << 4 | digitAt(spelt, at * 2 + 1));
            }
            return octets;
        }

        private static int digitAt(String spelt, int at) {
            int digit = DIGITS.indexOf(Character.toLowerCase(spelt.charAt(at)));
            if (digit < 0) {
                throw new IllegalArgumentException("not a digit: " + spelt.charAt(at));
            }
            return digit;
        }
    }
}
