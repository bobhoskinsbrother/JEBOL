package org.jebol.domain.eval;

/** A base an optional part adds to ENBASE and DEBASE. */
public interface OptionalBase {

    int base();

    /** Throws {@link ArithmeticException} when the octets are more than the base can carry. */
    String enbase(byte[] octets);

    /** Throws {@link IllegalArgumentException} when the text is not in this base. */
    byte[] debase(String text);
}
