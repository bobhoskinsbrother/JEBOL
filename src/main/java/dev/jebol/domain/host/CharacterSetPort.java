package dev.jebol.domain.host;

public interface CharacterSetPort {

    boolean has(String name);

    String decode(byte[] octets, String name);

    byte[] encode(String text, String name);
}
