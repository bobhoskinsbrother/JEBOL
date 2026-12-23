package org.jebol.domain.eval;

import java.security.SecureRandom;
import java.util.function.LongSupplier;

public final class SecureDrawing extends RandomDrawing {

    private static final SecureRandom RANDOMLY = new SecureRandom();
    private static final double TWO_TO_SIXTY_FOURTH = 0x1p64;
    private static final double ONE_OVER_TWO_TO_SIXTY_FOURTH = 0x1p-64;
    private static final long LARGEST_UNSIGNED = -1L;

    private final LongSupplier numbers;

    public SecureDrawing() {
        this(RANDOMLY::nextLong);
    }

    SecureDrawing(LongSupplier numbers) {
        this.numbers = numbers;
    }

    @Override
    public long next() {
        return numbers.getAsLong();
    }

    @Override
    public long upTo(long limit) {
        if (limit == 0) {
            return 0;
        }
        long span = limit < 0 ? -limit : limit;
        long lastExactMultiple = LARGEST_UNSIGNED
                - Long.remainderUnsigned(LARGEST_UNSIGNED - span + 1, span);
        long drawn;
        do {
            drawn = next();
        } while (Long.compareUnsigned(drawn, lastExactMultiple) > 0);
        long picked = Long.remainderUnsigned(drawn, span) + 1;
        return limit > 0 ? picked : -picked;
    }

    @Override
    public double fraction() {
        double drawn = next();
        return (drawn < 0 ? drawn + TWO_TO_SIXTY_FOURTH : drawn)
                * ONE_OVER_TWO_TO_SIXTY_FOURTH;
    }
}
