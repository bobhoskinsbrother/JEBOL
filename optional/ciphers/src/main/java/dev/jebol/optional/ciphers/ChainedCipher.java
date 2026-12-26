package dev.jebol.optional.ciphers;

import dev.jebol.domain.cipher.BlockKeying;
import dev.jebol.domain.cipher.BlockModes;
import dev.jebol.domain.cipher.CipherWork;
import dev.jebol.domain.cipher.OneBlock;
import dev.jebol.domain.cipher.RunningCipher;

final class ChainedCipher implements RunningCipher {

    enum Chain { THROUGH_PORT_VECTOR, THROUGH_COPY_OF_VECTOR }

    private final CipherWork work;
    private final BlockKeying keying;
    private final int keyOctets;
    private final int blockOctets;
    private final Chain chain;
    private OneBlock keyed;
    private byte[] chaining;

    ChainedCipher(CipherWork work, BlockKeying keying, int keyOctets, int blockOctets, Chain chain) {
        this.work = work;
        this.keying = keying;
        this.keyOctets = keyOctets;
        this.blockOctets = blockOctets;
        this.chain = chain;
    }

    @Override
    public int blockOctets() {
        return blockOctets;
    }

    @Override
    public boolean start() {
        keyed = keying.keyWith(work.key(keyOctets), work.deciphering());
        chaining = chain == Chain.THROUGH_PORT_VECTOR ? work.vectorInPlace() : work.vectorInPlace().clone();
        return true;
    }

    @Override
    public int write(byte[] octets) {
        if (keyed == null) {
            return REFUSED;
        }
        byte[] whole = BlockModes.keepWholeBlocks(octets, blockOctets);
        work.emit(work.deciphering() ? decipher(whole) : encipher(whole));
        return whole.length;
    }

    private byte[] encipher(byte[] octets) {
        byte[] answer = new byte[octets.length];
        for (int at = 0; at < octets.length; at += blockOctets) {
            byte[] combined = BlockModes.readBlockAt(octets, at, blockOctets);
            combineWithChain(combined);
            byte[] enciphered = keyed.encipher(combined);
            System.arraycopy(enciphered, 0, answer, at, blockOctets);
            System.arraycopy(enciphered, 0, chaining, 0, blockOctets);
        }
        return answer;
    }

    private byte[] decipher(byte[] octets) {
        byte[] answer = new byte[octets.length];
        for (int at = 0; at < octets.length; at += blockOctets) {
            byte[] block = BlockModes.readBlockAt(octets, at, blockOctets);
            byte[] deciphered = keyed.encipher(block.clone());
            combineWithChain(deciphered);
            System.arraycopy(deciphered, 0, answer, at, blockOctets);
            System.arraycopy(block, 0, chaining, 0, blockOctets);
        }
        return answer;
    }

    private void combineWithChain(byte[] block) {
        for (int at = 0; at < blockOctets; at++) {
            block[at] ^= chaining[at];
        }
    }
}
