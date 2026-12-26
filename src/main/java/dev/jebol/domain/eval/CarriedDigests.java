package dev.jebol.domain.eval;

import dev.jebol.domain.eval.hashing.XxHash;
import dev.jebol.domain.eval.hashing.XxHash3;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.function.UnaryOperator;

final class CarriedDigests {

    private static final int XXHASH_KEY_BLOCK_BYTES = 64;

    private CarriedDigests() {
    }

    private static final class FoundOncePerProcess {
        static final Map<String, CarriedDigest> FOUND = findInCoreAndOnClasspath();
    }

    static Optional<CarriedDigest> named(String method) {
        return Optional.ofNullable(FoundOncePerProcess.FOUND.get(method));
    }

    private static Map<String, CarriedDigest> findInCoreAndOnClasspath() {
        Map<String, CarriedDigest> found = new HashMap<>();
        for (CarriedDigest each : listXxHashes()) {
            found.put(each.method(), each);
        }
        for (OptionalDigests part : ServiceLoader.load(OptionalDigests.class)) {
            for (CarriedDigest each : part.digests()) {
                found.put(each.method(), each);
            }
        }
        return Collections.unmodifiableMap(found);
    }

    private static List<CarriedDigest> listXxHashes() {
        XxHash xxHash = new XxHash();
        XxHash3 xxHash3 = new XxHash3();
        return List.of(
                carryWhole("xxh3", xxHash3::of64MostSignificantByteFirst),
                carryWhole("xxh32", xxHash::of32MostSignificantByteFirst),
                carryWhole("xxh64", xxHash::of64MostSignificantByteFirst),
                carryWhole("xxh128", xxHash3::of128MostSignificantByteFirst));
    }

    private static CarriedDigest carryWhole(String method, UnaryOperator<byte[]> digesting) {
        return new CarriedDigest(method, XXHASH_KEY_BLOCK_BYTES, () -> new KeptOctetsDigest(digesting));
    }
}
