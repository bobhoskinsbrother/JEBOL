package org.jebol.adapter.dbus;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

public record DBusMessage(Type type, int flags, int serial, Map<Integer, Object> fields, String signature,
                          List<Object> body) {

    public enum Type {
        INVALID, METHOD_CALL, METHOD_RETURN, ERROR, SIGNAL
    }

    static final int NO_REPLY_EXPECTED = 0x1;
    private static final int PATH = 1;
    private static final int INTERFACE = 2;
    private static final int MEMBER = 3;
    private static final int ERROR_NAME = 4;
    private static final int REPLY_SERIAL = 5;
    private static final int DESTINATION = 6;
    private static final int SENDER = 7;
    private static final int SIGNATURE = 8;
    private static final byte LITTLE = 'l';
    private static final int PROTOCOL_VERSION = 1;
    private static final int FIXED_HEADER = 16;

    public static DBusMessage methodCall(int serial, String destination, String path, String interfaceName,
                                         String member, String signature, List<?> body) {
        Map<Integer, Object> fields = new TreeMap<>();
        fields.put(PATH, path);
        fields.put(INTERFACE, interfaceName);
        fields.put(MEMBER, member);
        fields.put(DESTINATION, destination);
        return new DBusMessage(Type.METHOD_CALL, 0, serial, withSignature(fields, signature), signature, List.copyOf(body));
    }

    public static DBusMessage methodReturn(int serial, DBusMessage call, String signature, List<?> body) {
        Map<Integer, Object> fields = new TreeMap<>();
        fields.put(REPLY_SERIAL, Integer.toUnsignedLong(call.serial()));
        call.sender().ifPresent(sender -> fields.put(DESTINATION, sender));
        return new DBusMessage(Type.METHOD_RETURN, 0, serial, withSignature(fields, signature), signature, List.copyOf(body));
    }

    public static DBusMessage error(int serial, DBusMessage call, String errorName, String text) {
        Map<Integer, Object> fields = new TreeMap<>();
        fields.put(REPLY_SERIAL, Integer.toUnsignedLong(call.serial()));
        fields.put(ERROR_NAME, errorName);
        call.sender().ifPresent(sender -> fields.put(DESTINATION, sender));
        return new DBusMessage(Type.ERROR, 0, serial, withSignature(fields, "s"), "s", List.of(text));
    }

    public static DBusMessage signal(int serial, String path, String interfaceName, String member,
                                     String signature, List<?> body) {
        Map<Integer, Object> fields = new TreeMap<>();
        fields.put(PATH, path);
        fields.put(INTERFACE, interfaceName);
        fields.put(MEMBER, member);
        return new DBusMessage(Type.SIGNAL, 0, serial, withSignature(fields, signature), signature, List.copyOf(body));
    }

    private static Map<Integer, Object> withSignature(Map<Integer, Object> fields, String signature) {
        if (!signature.isEmpty()) {
            fields.put(SIGNATURE, signature);
        }
        return fields;
    }

    public Optional<String> path() {
        return field(PATH);
    }

    public Optional<String> interfaceName() {
        return field(INTERFACE);
    }

    public Optional<String> member() {
        return field(MEMBER);
    }

    public Optional<String> errorName() {
        return field(ERROR_NAME);
    }

    public Optional<String> destination() {
        return field(DESTINATION);
    }

    public Optional<String> sender() {
        return field(SENDER);
    }

    public Optional<Integer> replySerial() {
        return Optional.ofNullable(fields.get(REPLY_SERIAL)).map(serial -> (int) ((Number) serial).longValue());
    }

    public boolean expectsReply() {
        return (flags & NO_REPLY_EXPECTED) == 0;
    }

    private Optional<String> field(int code) {
        return Optional.ofNullable(fields.get(code)).map(String.class::cast);
    }

    public byte[] encode() {
        byte[] encodedBody = DBusWire.encode(signature, body);
        DBusWire.Writer header = new DBusWire.Writer();
        header.writeByte(LITTLE);
        header.writeByte(type.ordinal());
        header.writeByte(flags);
        header.writeByte(PROTOCOL_VERSION);
        header.writeInt(encodedBody.length);
        header.writeInt(serial);
        List<Object> headerFields = new ArrayList<>();
        fields.forEach((code, value) -> headerFields.add(List.of((byte) (int) code,
                new DBusVariant(signatureOfField(code), value))));
        header.write("a(yv)", headerFields);
        header.pad(8);
        byte[] head = header.bytes();
        byte[] whole = new byte[head.length + encodedBody.length];
        System.arraycopy(head, 0, whole, 0, head.length);
        System.arraycopy(encodedBody, 0, whole, head.length, encodedBody.length);
        return whole;
    }

    private static String signatureOfField(int code) {
        return switch (code) {
            case PATH -> "o";
            case REPLY_SERIAL -> "u";
            case SIGNATURE -> "g";
            default -> "s";
        };
    }

    public static Optional<DBusMessage> read(ByteBuffer arrived) {
        int start = arrived.position();
        if (arrived.remaining() < FIXED_HEADER) {
            return Optional.empty();
        }
        ByteOrder order = arrived.get(start) == LITTLE ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN;
        ByteBuffer view = arrived.duplicate().order(order);
        int bodyLength = view.getInt(start + 4);
        int fieldsLength = view.getInt(start + 12);
        int headerLength = FIXED_HEADER + fieldsLength;
        int paddedHeader = (headerLength + 7) & ~7;
        int total = paddedHeader + bodyLength;
        if (arrived.remaining() < total) {
            return Optional.empty();
        }
        byte[] bytes = new byte[total];
        arrived.get(bytes);
        DBusWire.Reader reader = new DBusWire.Reader(ByteBuffer.wrap(bytes).order(order), 0);
        reader.skipTo(12);
        @SuppressWarnings("unchecked")
        List<List<Object>> headerFields = (List<List<Object>>) reader.read("a(yv)");
        Map<Integer, Object> fields = new TreeMap<>();
        for (List<Object> field : headerFields) {
            fields.put(Byte.toUnsignedInt((Byte) field.get(0)), ((DBusVariant) field.get(1)).value());
        }
        String signature = Optional.ofNullable(fields.get(SIGNATURE)).map(String.class::cast).orElse("");
        Type type = bytes[1] > 0 && bytes[1] < Type.values().length ? Type.values()[bytes[1]] : Type.INVALID;
        List<Object> body = DBusWire.decode(signature, bytes, paddedHeader, order);
        return Optional.of(new DBusMessage(type, bytes[2], ByteBuffer.wrap(bytes).order(order).getInt(8),
                fields, signature, body));
    }
}
