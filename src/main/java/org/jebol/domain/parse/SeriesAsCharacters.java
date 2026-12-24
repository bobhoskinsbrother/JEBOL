package org.jebol.domain.parse;

import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.ImageStorage;
import org.jebol.domain.value.ImageValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.VectorValue;

final class SeriesAsCharacters {

    private static final int[] CHANNELS_AS_STORED = {3, 2, 1, 4};

    private SeriesAsCharacters() {
    }

    static int[] read(RebolSeries source) {
        return switch (source) {
            case AnyStringValue text -> text.atIndex(1).text().codePoints().toArray();
            case BinaryValue bytes -> readOctets(bytes);
            case VectorValue numbers -> readFirstOctets(numbers);
            case ImageValue picture -> readFirstOctets(picture.storage());
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, source);
        };
    }

    private static int[] readOctets(BinaryValue bytes) {
        int[] octets = new int[bytes.storageLength()];
        for (int at = 0; at < octets.length; at++) {
            octets[at] = bytes.storage().at(at + 1);
        }
        return octets;
    }

    private static int[] readFirstOctets(VectorValue numbers) {
        int octetsInElement = numbers.kind().bytes();
        int[] octets = new int[numbers.storageLength()];
        for (int at = 0; at < octets.length; at++) {
            long element = numbers.storage().at(at / octetsInElement + 1);
            octets[at] = Byte.toUnsignedInt((byte) (element >>> at % octetsInElement * Byte.SIZE));
        }
        return octets;
    }

    private static int[] readFirstOctets(ImageStorage pixels) {
        int channels = CHANNELS_AS_STORED.length;
        int[] octets = new int[pixels.length()];
        for (int at = 0; at < octets.length; at++) {
            octets[at] = pixels.readChannelAt(at / channels + 1, CHANNELS_AS_STORED[at % channels]);
        }
        return octets;
    }
}
