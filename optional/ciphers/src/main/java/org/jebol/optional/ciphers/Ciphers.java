package org.jebol.optional.ciphers;

import org.jebol.domain.cipher.Aes;
import org.jebol.domain.cipher.BlockKeying;
import org.jebol.domain.cipher.CarriedCipher;
import org.jebol.domain.cipher.CodebookCipher;
import org.jebol.domain.cipher.GaloisCipher;
import org.jebol.domain.cipher.Keystream;
import org.jebol.domain.cipher.OptionalCiphers;
import org.jebol.optional.ciphers.ChainedCipher.Chain;

import java.util.ArrayList;
import java.util.List;

public final class Ciphers implements OptionalCiphers {

    private static final int DES_KEY = 8;
    private static final int TRIPLE_DES_KEY = 24;

    @Override
    public List<CarriedCipher> ciphers() {
        List<CarriedCipher> ciphers = new ArrayList<>();
        for (int bits : new int[] {128, 192, 256}) {
            String aes = "aes-" + bits;
            ciphers.add(chain(aes + "-cbc", Aes::keyWith, bits / Byte.SIZE, Aes.BLOCK, Chain.THROUGH_PORT_VECTOR));
            ciphers.add(count(aes + "-ccm", Aes::keyWith, bits / Byte.SIZE));
            addEveryMode(ciphers, "camellia-" + bits, Camellia::keyWith, bits / Byte.SIZE, Camellia.BLOCK);
            addEveryMode(ciphers, "aria-" + bits, Aria::keyWith, bits / Byte.SIZE, Aria.BLOCK);
        }
        ciphers.add(new CarriedCipher("chacha20", ChaChaCipher::new));
        ciphers.add(new CarriedCipher("chacha20-poly1305", ChaChaWithPoly1305::new));
        ciphers.add(codebook("des_ecb", Des::keyWith, DES_KEY, Des.BLOCK));
        ciphers.add(codebook("des3_ecb", Des::tripleKeyWith, TRIPLE_DES_KEY, Des.BLOCK));
        ciphers.add(chain("des_cbc", Des::keyWith, DES_KEY, Des.BLOCK, Chain.THROUGH_PORT_VECTOR));
        ciphers.add(chain("des3_cbc", Des::tripleKeyWith, TRIPLE_DES_KEY, Des.BLOCK, Chain.THROUGH_PORT_VECTOR));
        return ciphers;
    }

    @Override
    public Keystream keyRc4(byte[] key) {
        return Rc4.keyWith(key);
    }

    private static void addEveryMode(
            List<CarriedCipher> ciphers, String family, BlockKeying keying, int keyOctets, int blockOctets) {
        ciphers.add(codebook(family + "-ecb", keying, keyOctets, blockOctets));
        ciphers.add(chain(family + "-cbc", keying, keyOctets, blockOctets, Chain.THROUGH_COPY_OF_VECTOR));
        ciphers.add(count(family + "-ccm", keying, keyOctets));
        ciphers.add(new CarriedCipher(family + "-gcm", work -> new GaloisCipher(work, keying, keyOctets)));
    }

    private static CarriedCipher codebook(String name, BlockKeying keying, int keyOctets, int blockOctets) {
        return new CarriedCipher(name, work -> new CodebookCipher(work, keying, keyOctets, blockOctets));
    }

    private static CarriedCipher chain(
            String name, BlockKeying keying, int keyOctets, int blockOctets, Chain chain) {
        return new CarriedCipher(name, work -> new ChainedCipher(work, keying, keyOctets, blockOctets, chain));
    }

    private static CarriedCipher count(String name, BlockKeying keying, int keyOctets) {
        return new CarriedCipher(name, work -> new CountingCipher(work, keying, keyOctets));
    }
}
