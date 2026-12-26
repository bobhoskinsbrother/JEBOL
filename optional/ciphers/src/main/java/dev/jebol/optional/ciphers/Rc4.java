package dev.jebol.optional.ciphers;

import dev.jebol.domain.cipher.Keystream;

final class Rc4 implements Keystream {

    private static final int PERMUTATION_SIZE = 256;

    private final int[] permutation = new int[PERMUTATION_SIZE];
    private int takenSoFar;
    private int swappedSoFar;

    private Rc4() {
    }

    static Rc4 keyWith(byte[] key) {
        Rc4 cipher = new Rc4();
        for (int at = 0; at < PERMUTATION_SIZE; at++) {
            cipher.permutation[at] = at;
        }
        if (key.length == 0) {
            return cipher;
        }
        int mixing = 0;
        for (int at = 0; at < PERMUTATION_SIZE; at++) {
            mixing = (mixing + cipher.permutation[at] + (key[at % key.length] & 0xFF))
                    % PERMUTATION_SIZE;
            cipher.swap(at, mixing);
        }
        return cipher;
    }

    @Override
    public int readNextOctet() {
        takenSoFar = (takenSoFar + 1) % PERMUTATION_SIZE;
        swappedSoFar = (swappedSoFar + permutation[takenSoFar]) % PERMUTATION_SIZE;
        swap(takenSoFar, swappedSoFar);
        return permutation[
                (permutation[takenSoFar] + permutation[swappedSoFar]) % PERMUTATION_SIZE];
    }

    private void swap(int here, int there) {
        int held = permutation[here];
        permutation[here] = permutation[there];
        permutation[there] = held;
    }
}
