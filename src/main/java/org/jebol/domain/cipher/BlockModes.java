package org.jebol.domain.cipher;

public final class BlockModes {

    private BlockModes() {
    }

    /**
     * Electronic codebook: every block on its own, which is why it is the one
     * nobody should use for a real message -- two identical blocks of plain
     * text give two identical blocks of cipher text, so the shape of the
     * message shows through.
     */
    public static byte[] runCodebook(OneBlock cipher, int width, byte[] octets) {
        byte[] answer = new byte[octets.length];
        for (int at = 0; at + width <= octets.length; at += width) {
            byte[] transformed = cipher.encipher(readBlockAt(octets, at, width));
            System.arraycopy(transformed, 0, answer, at, width);
        }
        return answer;
    }

    /**
     * Cipher block chaining, enciphering: each block is combined with the
     * cipher text before it, so the same block twice gives two answers. The
     * vector is one block wide, and is left holding the last block out, so a
     * second call carries on from the first.
     */
    public static byte[] chainForwards(
            OneBlock cipher, byte[] vector, byte[] octets) {

        int width = vector.length;
        byte[] answer = new byte[octets.length];
        for (int at = 0; at + width <= octets.length; at += width) {
            byte[] combined = new byte[width];
            for (int within = 0; within < width; within++) {
                combined[within] = (byte) (octets[at + within] ^ vector[within]);
            }
            byte[] transformed = cipher.encipher(combined);
            System.arraycopy(transformed, 0, answer, at, width);
            System.arraycopy(transformed, 0, vector, 0, width);
        }
        return answer;
    }

    public static byte[] chainBackwards(
            OneBlock cipher, byte[] vector, byte[] octets) {

        int width = vector.length;
        byte[] answer = new byte[octets.length];
        for (int at = 0; at + width <= octets.length; at += width) {
            byte[] keptBeforeVectorIsOverwritten = readBlockAt(octets, at, width);
            byte[] undone = cipher.encipher(keptBeforeVectorIsOverwritten);
            for (int within = 0; within < width; within++) {
                answer[at + within] = (byte) (undone[within] ^ vector[within]);
            }
            System.arraycopy(keptBeforeVectorIsOverwritten, 0, vector, 0, width);
        }
        return answer;
    }

    private static byte[] readBlockAt(byte[] octets, int at, int width) {
        byte[] block = new byte[width];
        System.arraycopy(octets, at, block, 0, width);
        return block;
    }
}
