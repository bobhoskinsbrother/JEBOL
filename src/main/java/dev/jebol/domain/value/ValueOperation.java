package dev.jebol.domain.value;

public interface ValueOperation {

    String spelling();

    boolean isBitwise();

    boolean worksOnVectors();

    boolean divides();

    boolean keepsDividendSign();

    boolean needsNonZeroDivisor();

    long onWholeElements(long ours, long theirs);

    default long onUnsignedElements(long ours, long theirs) {
        return onWholeElements(ours, theirs);
    }

    double onMeasuredElements(double ours, double theirs);
}
