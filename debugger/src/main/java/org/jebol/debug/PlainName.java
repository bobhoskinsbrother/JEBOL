package org.jebol.debug;

import org.jebol.domain.read.Transcoder;
import org.jebol.domain.value.AnyPathValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Molder;
import org.jebol.domain.value.PathValue;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;

public final class PlainName {

    private PlainName() {
    }

    public static Optional<String> findCodeThatReads(String source) {
        Transcoder.Reading reading = Transcoder.read(source, 1, Transcoder.Extent.WHOLE_SOURCE, new NothingIsMade(),
                Transcoder.Errors.STOP_READ, Optional.empty());
        List<Value> read = reading.valuesReadBeforeStopping();
        if (reading.whyItStopped().isPresent() || read.size() != 1) {
            return Optional.empty();
        }
        return switch (read.get(0)) {
            case AnyWordValue word -> Optional.of(":" + word.spelling());
            case AnyPathValue path when path.remaining().stream().allMatch(PlainName::isPlain) ->
                    Optional.of(":" + Molder.mold(PathValue.of(path.remaining())));
            default -> Optional.empty();
        };
    }

    private static boolean isPlain(Value segment) {
        return segment instanceof AnyWordValue || segment instanceof IntegerValue;
    }
}
