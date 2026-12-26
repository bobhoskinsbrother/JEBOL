package dev.jebol.optional.imagecodecs;

import dev.jebol.domain.eval.Codecs;
import dev.jebol.domain.eval.OptionalCodec;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.ImageValue;
import dev.jebol.domain.value.Value;

public final class QoiCodec implements OptionalCodec {

    private static final int YES = 0;

    private static final int NO = 1;

    @Override
    public String codecName() {
        return "qoi";
    }

    @Override
    public Codecs.Answer run(Codecs.Action action, Value data) {
        return switch (action) {
            case IDENTIFY -> Codecs.Answer.checkAnswer(
                    Qoi.identifies(((BinaryValue) data).octetsFromHere()) ? YES : NO);
            case DECODE -> decode(((BinaryValue) data).octetsFromHere());
            case ENCODE -> Codecs.Answer.answerWithBinary(writeBytesBlueFirst((ImageValue) data));
        };
    }

    private Codecs.Answer decode(byte[] bytes) {
        Qoi.Decoded read = Qoi.decode(bytes);
        if (read == null) {
            return Codecs.Answer.answerNotAvailable();
        }
        ImageValue picture = ImageValue.of(read.wide(), read.high());
        byte[] pixels = read.pixels();
        for (int pixel = 1; pixel <= read.wide() * read.high(); pixel++) {
            int at = (pixel - 1) * 4;
            picture.storage().setColourAt(pixel,
                    pixels[at + 2] & 0xFF, pixels[at + 1] & 0xFF, pixels[at] & 0xFF);
            picture.storage().setAlphaAt(pixel, pixels[at + 3] & 0xFF);
        }
        return new Codecs.Answer(Codecs.Answer.Kind.IMAGE, picture, 0);
    }

    private Value writeBytesBlueFirst(ImageValue picture) {
        int wide = picture.storage().wide();
        int high = picture.storage().high();
        byte[] pixels = new byte[wide * high * 4];
        for (int pixel = 1; pixel <= wide * high; pixel++) {
            int[] channels = picture.storage().readPixelAt(pixel);
            int at = (pixel - 1) * 4;
            pixels[at] = (byte) channels[2];
            pixels[at + 1] = (byte) channels[1];
            pixels[at + 2] = (byte) channels[0];
            pixels[at + 3] = (byte) channels[3];
        }
        return BinaryValue.ofBytes(Qoi.encode(wide, high, pixels));
    }
}
