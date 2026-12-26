package dev.jebol.application;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;

public final class CarriedArchives {

    private CarriedArchives() {
    }

    public static byte[] bytes(String name) {
        try {
            return Files.readAllBytes(CarriedFixtures.file("archives/" + name));
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    public static String asBinary(String name) {
        return "#{" + HexBytes.upper(bytes(name)) + "}";
    }
}
