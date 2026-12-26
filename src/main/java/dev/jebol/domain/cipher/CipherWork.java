package dev.jebol.domain.cipher;

import java.util.Arrays;

public final class CipherWork {

    public enum Stage { NEEDS_START, NOTHING_TO_READ, HEADER_TAKEN, SOMETHING_TO_READ, FINISHED }

    private static final int LONGEST_KEY = 32;
    private static final int LONGEST_VECTOR = 16;

    private final byte[] key = new byte[LONGEST_KEY];
    private final byte[] vector = new byte[LONGEST_VECTOR];
    private int vectorLength;
    private boolean deciphering;
    private int tagOctets;
    private int headerOctets;
    private byte[] output = new byte[0];
    private Stage stage = Stage.NEEDS_START;

    public void setKey(byte[] octets) {
        replace(key, octets);
    }

    public void setVector(byte[] octets) {
        replace(vector, octets);
        vectorLength = Math.min(octets.length, LONGEST_VECTOR);
    }

    public void setDeciphering(boolean deciphering) {
        this.deciphering = deciphering;
    }

    public void setTagOctets(int tagOctets) {
        this.tagOctets = tagOctets;
    }

    public void setHeaderOctets(int headerOctets) {
        this.headerOctets = headerOctets;
    }

    public byte[] key(int octets) {
        return Arrays.copyOf(key, octets);
    }

    public byte[] vectorInPlace() {
        return vector;
    }

    public byte[] vectorAsGiven() {
        return Arrays.copyOf(vector, vectorLength);
    }

    public void clampVector(int shortest, int longest) {
        vectorLength = Math.max(shortest, Math.min(longest, vectorLength));
    }

    public boolean deciphering() {
        return deciphering;
    }

    public int tagOctets() {
        return tagOctets;
    }

    public int headerOctets() {
        return headerOctets;
    }

    public Stage stage() {
        return stage;
    }

    public void moveTo(Stage next) {
        stage = next;
    }

    public void startAfresh() {
        output = new byte[0];
        stage = Stage.NOTHING_TO_READ;
    }

    public void emit(byte[] octets) {
        int already = output.length;
        output = Arrays.copyOf(output, already + octets.length);
        System.arraycopy(octets, 0, output, already, octets.length);
        stage = Stage.SOMETHING_TO_READ;
    }

    public byte[] takeOutput() {
        byte[] taken = output;
        output = new byte[0];
        stage = Stage.NOTHING_TO_READ;
        return taken;
    }

    private static void replace(byte[] kept, byte[] given) {
        Arrays.fill(kept, (byte) 0);
        System.arraycopy(given, 0, kept, 0, Math.min(given.length, kept.length));
    }
}
