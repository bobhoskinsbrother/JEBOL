package org.jebol.domain.cipher;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;

public final class CarriedCiphers {

    private static final List<String> IN_CATALOGUE_ORDER = List.of(
            "aes-128-ecb", "aes-192-ecb", "aes-256-ecb",
            "aes-128-cbc", "aes-192-cbc", "aes-256-cbc",
            "aes-128-ccm", "aes-192-ccm", "aes-256-ccm",
            "aes-128-gcm", "aes-192-gcm", "aes-256-gcm",
            "camellia-128-ecb", "camellia-192-ecb", "camellia-256-ecb",
            "camellia-128-cbc", "camellia-192-cbc", "camellia-256-cbc",
            "camellia-128-ccm", "camellia-192-ccm", "camellia-256-ccm",
            "camellia-128-gcm", "camellia-192-gcm", "camellia-256-gcm",
            "aria-128-ecb", "aria-192-ecb", "aria-256-ecb",
            "aria-128-cbc", "aria-192-cbc", "aria-256-cbc",
            "aria-128-ccm", "aria-192-ccm", "aria-256-ccm",
            "aria-128-gcm", "aria-192-gcm", "aria-256-gcm",
            "chacha20", "chacha20-poly1305",
            "des_ecb", "des3_ecb", "des_cbc", "des3_cbc");

    private CarriedCiphers() {
    }

    private static final class FoundOncePerProcess {
        static final List<OptionalCiphers> PARTS = findOnClasspath();
        static final Map<String, CarriedCipher> FOUND = findInCoreAndIn(PARTS);
    }

    public static List<String> names() {
        List<String> names = new ArrayList<>(IN_CATALOGUE_ORDER);
        names.retainAll(FoundOncePerProcess.FOUND.keySet());
        return List.copyOf(names);
    }

    public static Optional<CarriedCipher> named(String name) {
        return Optional.ofNullable(FoundOncePerProcess.FOUND.get(name));
    }

    public static Optional<OptionalCiphers> rc4() {
        return FoundOncePerProcess.PARTS.stream().findFirst();
    }

    private static List<OptionalCiphers> findOnClasspath() {
        List<OptionalCiphers> parts = new ArrayList<>();
        for (OptionalCiphers part : ServiceLoader.load(OptionalCiphers.class)) {
            parts.add(part);
        }
        return List.copyOf(parts);
    }

    private static Map<String, CarriedCipher> findInCoreAndIn(List<OptionalCiphers> parts) {
        Map<String, CarriedCipher> found = new HashMap<>();
        for (CarriedCipher cipher : listAesInCore()) {
            found.put(cipher.name(), cipher);
        }
        for (OptionalCiphers part : parts) {
            for (CarriedCipher cipher : part.ciphers()) {
                found.put(cipher.name(), cipher);
            }
        }
        return Collections.unmodifiableMap(found);
    }

    private static List<CarriedCipher> listAesInCore() {
        List<CarriedCipher> ciphers = new ArrayList<>();
        for (int bits : new int[] {128, 192, 256}) {
            int keyOctets = bits / Byte.SIZE;
            ciphers.add(new CarriedCipher("aes-" + bits + "-ecb",
                    work -> new CodebookCipher(work, Aes::keyWith, keyOctets, Aes.BLOCK)));
            ciphers.add(new CarriedCipher("aes-" + bits + "-gcm",
                    work -> new GaloisCipher(work, Aes::keyWith, keyOctets)));
        }
        return ciphers;
    }
}
