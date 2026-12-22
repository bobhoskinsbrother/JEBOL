package org.jebol.domain.cipher;

public final class CodebookCipher implements RunningCipher {

    private final CipherWork work;
    private final BlockKeying keying;
    private final int keyOctets;
    private final int blockOctets;
    private OneBlock keyed;

    public CodebookCipher(CipherWork work, BlockKeying keying, int keyOctets, int blockOctets) {
        this.work = work;
        this.keying = keying;
        this.keyOctets = keyOctets;
        this.blockOctets = blockOctets;
    }

    @Override
    public int blockOctets() {
        return blockOctets;
    }

    @Override
    public boolean start() {
        keyed = keying.keyWith(work.key(keyOctets), work.deciphering());
        return true;
    }

    @Override
    public int write(byte[] octets) {
        if (keyed == null) {
            return REFUSED;
        }
        byte[] whole = BlockModes.keepWholeBlocks(octets, blockOctets);
        work.emit(BlockModes.runCodebook(keyed, blockOctets, whole));
        return whole.length;
    }
}
