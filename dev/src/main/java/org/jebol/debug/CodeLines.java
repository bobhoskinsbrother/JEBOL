package org.jebol.debug;

import org.jebol.domain.read.HeaderSearch;
import org.jebol.domain.read.Transcoder;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.BlockStorage;
import org.jebol.domain.value.SourceOrigin;

import java.nio.charset.StandardCharsets;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.TreeSet;

final class CodeLines {

    private static final int ITEMS_OF_HEADER = 2;
    private static final String FILE_NOBODY_SEES = "";

    private final NavigableSet<Integer> lines = new TreeSet<>();
    private boolean isUnreadable;

    private CodeLines() {
    }

    static CodeLines readFrom(String source) {
        CodeLines found = new CodeLines();
        byte[] octets = source.getBytes(StandardCharsets.UTF_8);
        OptionalInt header = new HeaderSearch(octets).findHeader();
        if (header.isEmpty()) {
            found.read(octets, 0, Transcoder.Extent.WHOLE_SOURCE)
                    .ifPresent(code -> found.collect(code.storage(), 1));
        } else if (octets[header.getAsInt()] == '[') {
            found.read(octets, header.getAsInt(), Transcoder.Extent.FIRST_VALUE)
                    .ifPresent(code -> found.collect(((AnyBlockValue) code.storage().at(1)).storage(),
                            ITEMS_OF_HEADER + 1));
        } else {
            found.read(octets, header.getAsInt(), Transcoder.Extent.WHOLE_SOURCE)
                    .ifPresent(code -> found.collect(code.storage(), ITEMS_OF_HEADER + 1));
        }
        return found;
    }

    OptionalInt findFrom(int line) {
        Integer next = isUnreadable ? Integer.valueOf(line) : lines.ceiling(line);
        return next == null ? OptionalInt.empty() : OptionalInt.of(next);
    }

    private Optional<AnyBlockValue> read(byte[] octets, int from, Transcoder.Extent extent) {
        String source = new String(octets, from, octets.length - from, StandardCharsets.UTF_8);
        Transcoder.Reading reading = Transcoder.read(source, 1, extent, new NothingIsMade(),
                Transcoder.Errors.STOP_READ,
                Optional.of(new SourceOrigin(FILE_NOBODY_SEES, 1 + countLinesEnded(octets, from))));
        isUnreadable = reading.whyItStopped().isPresent();
        return isUnreadable ? Optional.empty() : Optional.of(reading.asBlock());
    }

    private static int countLinesEnded(byte[] octets, int before) {
        int ended = 0;
        for (int at = 0; at < before; at++) {
            if (octets[at] == '\n' || octets[at] == '\r' && octets[at + 1] != '\n') {
                ended++;
            }
        }
        return ended;
    }

    private void collect(BlockStorage code, int from) {
        for (int at = from; at <= code.length(); at++) {
            if (code.lineAt(at) > 0) {
                lines.add(code.lineAt(at));
            }
            if (code.at(at) instanceof AnyBlockValue nested) {
                collect(nested.storage(), 1);
            }
        }
    }
}
