package org.jebol.adapter.dbus;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class TheDBusWireFormatTest {

    private static String hex(byte[] bytes) {
        return HexFormat.of().formatHex(bytes);
    }

    @Test
    @DisplayName("a string is its length, its UTF-8 bytes and a nul")
    void string() {
        assertThat(hex(DBusWire.encode("s", List.of("abc")))).isEqualTo("0300000061626300");
    }

    @Test
    @DisplayName("a byte then a uint32 pads the uint32 to four")
    void padding() {
        assertThat(hex(DBusWire.encode("yu", List.of((byte) 1, 2L)))).isEqualTo("0100000002000000");
    }

    @Test
    @DisplayName("an array's length counts its elements and not the padding before the first")
    void arrayLength() {
        assertThat(hex(DBusWire.encode("at", List.of(List.of(1L)))))
                .isEqualTo("08000000" + "00000000" + "0100000000000000");
    }

    @Test
    @DisplayName("a dictionary of variants is written and read back")
    void dictionaryOfVariants() {
        Map<String, Object> hints = new LinkedHashMap<>();
        hints.put("desktop-entry", DBusVariant.ofString("org.jebol.example.notes"));
        hints.put("urgent", DBusVariant.ofBoolean(true));
        List<Object> values = List.of("app", 7L, "", "Backup", "Done", List.of("default", "Open"), hints, -1);
        String signature = "susssasa{sv}i";
        assertThat(DBusWire.decode(signature, DBusWire.encode(signature, values), 0, ByteOrder.LITTLE_ENDIAN))
                .isEqualTo(values);
    }

    @Test
    @DisplayName("a struct and an array of variants are written and read back")
    void structAndVariants() {
        List<Object> values = List.of(List.of("org.jebol.example.notes", "tinbox",
                Map.of("title", DBusVariant.ofString("Backup"))), List.of(DBusVariant.ofString("tinbox")));
        String signature = "(ssa{sv})av";
        assertThat(DBusWire.decode(signature, DBusWire.encode(signature, values), 0, ByteOrder.LITTLE_ENDIAN))
                .isEqualTo(values);
    }

    @Test
    @DisplayName("a method call is written with its header and read back whole")
    void messageRoundTrip() {
        DBusMessage call = DBusMessage.methodCall(5, "org.freedesktop.Notifications", "/org/freedesktop/Notifications",
                "org.freedesktop.Notifications", "CloseNotification", "u", List.of(9L));
        DBusMessage read = DBusMessage.read(ByteBuffer.wrap(call.encode())).orElseThrow();
        assertThat(read.type()).isEqualTo(DBusMessage.Type.METHOD_CALL);
        assertThat(read.serial()).isEqualTo(5);
        assertThat(read.destination()).contains("org.freedesktop.Notifications");
        assertThat(read.path()).contains("/org/freedesktop/Notifications");
        assertThat(read.member()).contains("CloseNotification");
        assertThat(read.signature()).isEqualTo("u");
        assertThat(read.body()).containsExactly(9L);
    }

    @Test
    @DisplayName("a message not yet wholly arrived is not read")
    void partialMessage() {
        byte[] whole = DBusMessage.methodCall(1, "a.b", "/a", "a.b", "C", "", List.of()).encode();
        assertThat(DBusMessage.read(ByteBuffer.wrap(whole, 0, whole.length - 1))).isEqualTo(Optional.empty());
    }
}
