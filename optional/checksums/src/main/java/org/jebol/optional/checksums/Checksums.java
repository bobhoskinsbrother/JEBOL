package org.jebol.optional.checksums;

import org.jebol.domain.eval.CarriedDigest;
import org.jebol.domain.eval.OptionalDigests;

import java.util.List;

public final class Checksums implements OptionalDigests {

    private static final int SHORT_KEY_BLOCK_BYTES = 64;

    private static final int LONG_KEY_BLOCK_BYTES = 128;

    @Override
    public List<CarriedDigest> digests() {
        return List.of(
                new CarriedDigest("md4", SHORT_KEY_BLOCK_BYTES, Md4::new),
                new CarriedDigest("ripemd160", SHORT_KEY_BLOCK_BYTES, RipeMd160::new),
                new CarriedDigest("sha3-224", SHORT_KEY_BLOCK_BYTES, () -> new Sha3(28)),
                new CarriedDigest("sha3-256", SHORT_KEY_BLOCK_BYTES, () -> new Sha3(32)),
                new CarriedDigest("sha3-384", LONG_KEY_BLOCK_BYTES, () -> new Sha3(48)),
                new CarriedDigest("sha3-512", LONG_KEY_BLOCK_BYTES, () -> new Sha3(64)));
    }
}
