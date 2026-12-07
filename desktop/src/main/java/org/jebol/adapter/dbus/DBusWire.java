package org.jebol.adapter.dbus;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class DBusWire {

    private DBusWire() {
    }

    static byte[] encode(String signature, List<?> values) {
        Writer writer = new Writer();
        List<String> types = DBusSignature.splitCompleteTypes(signature);
        if (types.size() != values.size()) {
            throw new IllegalArgumentException(signature + " takes " + types.size() + " values, not " + values.size());
        }
        for (int at = 0; at < types.size(); at++) {
            writer.write(types.get(at), values.get(at));
        }
        return writer.bytes();
    }

    static List<Object> decode(String signature, byte[] bytes, int offset, ByteOrder order) {
        Reader reader = new Reader(ByteBuffer.wrap(bytes).order(order), offset);
        List<Object> values = new ArrayList<>();
        for (String type : DBusSignature.splitCompleteTypes(signature)) {
            values.add(reader.read(type));
        }
        return values;
    }

    static final class Writer {

        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        byte[] bytes() {
            return out.toByteArray();
        }

        int position() {
            return out.size();
        }

        void pad(int alignment) {
            while (out.size() % alignment != 0) {
                out.write(0);
            }
        }

        void writeByte(int value) {
            out.write(value);
        }

        void writeInt(int value) {
            pad(4);
            writeRaw(value, 4);
        }

        private void writeRaw(long value, int width) {
            for (int at = 0; at < width; at++) {
                out.write((int) (value >>> (8 * at)) & 0xFF);
            }
        }

        void writeString(String text) {
            byte[] encoded = text.getBytes(StandardCharsets.UTF_8);
            writeInt(encoded.length);
            out.writeBytes(encoded);
            out.write(0);
        }

        void writeSignature(String signature) {
            byte[] encoded = signature.getBytes(StandardCharsets.US_ASCII);
            out.write(encoded.length);
            out.writeBytes(encoded);
            out.write(0);
        }

        void patchInt(int at, int value) {
            byte[] sofar = out.toByteArray();
            for (int each = 0; each < 4; each++) {
                sofar[at + each] = (byte) (value >>> (8 * each));
            }
            out.reset();
            out.writeBytes(sofar);
        }

        void write(String type, Object value) {
            switch (type.charAt(0)) {
                case 'y' -> writeByte(((Number) value).intValue());
                case 'b' -> writeInt((Boolean) value ? 1 : 0);
                case 'n', 'q' -> {
                    pad(2);
                    writeRaw(((Number) value).longValue(), 2);
                }
                case 'i', 'u', 'h' -> writeInt((int) ((Number) value).longValue());
                case 'x', 't' -> {
                    pad(8);
                    writeRaw(((Number) value).longValue(), 8);
                }
                case 'd' -> {
                    pad(8);
                    writeRaw(Double.doubleToRawLongBits(((Number) value).doubleValue()), 8);
                }
                case 's', 'o' -> writeString((String) value);
                case 'g' -> writeSignature((String) value);
                case 'v' -> {
                    DBusVariant variant = (DBusVariant) value;
                    writeSignature(variant.signature());
                    write(variant.signature(), variant.value());
                }
                case 'a' -> writeArray(type.substring(1), value);
                case '(' -> writeStruct(type, (List<?>) value);
                default -> throw new IllegalArgumentException("JEBOL writes no D-Bus " + type);
            }
        }

        private void writeArray(String element, Object value) {
            pad(4);
            int lengthAt = position();
            writeRaw(0, 4);
            pad(DBusSignature.alignmentOf(element));
            int start = position();
            if (element.charAt(0) == '{') {
                List<String> keyAndValue = DBusSignature.splitCompleteTypes(DBusSignature.insideBrackets(element));
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                    pad(8);
                    write(keyAndValue.get(0), entry.getKey());
                    write(keyAndValue.get(1), entry.getValue());
                }
            } else {
                for (Object each : (List<?>) value) {
                    write(element, each);
                }
            }
            patchInt(lengthAt, position() - start);
        }

        private void writeStruct(String type, List<?> fields) {
            pad(8);
            List<String> types = DBusSignature.splitCompleteTypes(DBusSignature.insideBrackets(type));
            for (int at = 0; at < types.size(); at++) {
                write(types.get(at), fields.get(at));
            }
        }
    }

    static final class Reader {

        private final ByteBuffer buffer;
        private final int origin;

        Reader(ByteBuffer buffer, int origin) {
            this.buffer = buffer;
            this.origin = origin;
            buffer.position(origin);
        }

        int position() {
            return buffer.position() - origin;
        }

        void skipTo(int relative) {
            buffer.position(origin + relative);
        }

        void align(int alignment) {
            while (position() % alignment != 0) {
                buffer.get();
            }
        }

        int readInt() {
            align(4);
            return buffer.getInt();
        }

        String readString() {
            int length = readInt();
            byte[] text = new byte[length];
            buffer.get(text);
            buffer.get();
            return new String(text, StandardCharsets.UTF_8);
        }

        String readSignature() {
            int length = Byte.toUnsignedInt(buffer.get());
            byte[] text = new byte[length];
            buffer.get(text);
            buffer.get();
            return new String(text, StandardCharsets.US_ASCII);
        }

        Object read(String type) {
            return switch (type.charAt(0)) {
                case 'y' -> buffer.get();
                case 'b' -> readInt() != 0;
                case 'n' -> {
                    align(2);
                    yield buffer.getShort();
                }
                case 'q' -> {
                    align(2);
                    yield Short.toUnsignedInt(buffer.getShort());
                }
                case 'i', 'h' -> readInt();
                case 'u' -> Integer.toUnsignedLong(readInt());
                case 'x', 't' -> {
                    align(8);
                    yield buffer.getLong();
                }
                case 'd' -> {
                    align(8);
                    yield buffer.getDouble();
                }
                case 's', 'o' -> readString();
                case 'g' -> readSignature();
                case 'v' -> {
                    String signature = readSignature();
                    yield new DBusVariant(signature, read(signature));
                }
                case 'a' -> readArray(type.substring(1));
                case '(' -> readStruct(type);
                default -> throw new IllegalArgumentException("JEBOL reads no D-Bus " + type);
            };
        }

        private Object readArray(String element) {
            int length = readInt();
            align(DBusSignature.alignmentOf(element));
            int end = position() + length;
            if (element.charAt(0) == '{') {
                List<String> keyAndValue = DBusSignature.splitCompleteTypes(DBusSignature.insideBrackets(element));
                Map<Object, Object> entries = new LinkedHashMap<>();
                while (position() < end) {
                    align(8);
                    Object key = read(keyAndValue.get(0));
                    entries.put(key, read(keyAndValue.get(1)));
                }
                return entries;
            }
            List<Object> items = new ArrayList<>();
            while (position() < end) {
                items.add(read(element));
            }
            return items;
        }

        private Object readStruct(String type) {
            align(8);
            List<Object> fields = new ArrayList<>();
            for (String each : DBusSignature.splitCompleteTypes(DBusSignature.insideBrackets(type))) {
                fields.add(read(each));
            }
            return fields;
        }
    }
}
