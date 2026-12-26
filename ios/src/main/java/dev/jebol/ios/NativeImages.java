package dev.jebol.ios;

import dev.jebol.domain.host.ImagePort;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Raised;
import dev.jebol.optional.imagecodecs.BitmapWriter;
import dev.jebol.optional.imagecodecs.GifDecoder;
import dev.jebol.optional.imagecodecs.GifEncoder;
import dev.jebol.optional.imagecodecs.PngDecoder;
import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class NativeImages implements ImagePort {

    private static final Set<String> DECODED = Set.of("png", "jpeg", "jpg", "gif", "bmp", "tiff", "webp");

    private static final Map<String, String> ENCODED_BY_THE_HOST = Map.of(
            "png", "png",
            "jpeg", "jpeg",
            "jpg", "jpeg",
            "tiff", "tiff");

    private static final String WRITTEN_AS_BITMAP = "bmp";

    private static final String WRITTEN_AS_GIF = "gif";

    private static final int CHANNELS = 4;

    @Override
    public boolean hasImageType(String type) {
        refuseWithoutCodec();
        return DECODED.contains(type.toLowerCase(Locale.ROOT));
    }

    @Override
    public Pixels decode(byte[] encoded, String type, int frame) {
        refuseWithoutCodec();
        if (GifDecoder.isGif(encoded)) {
            return GifDecoder.decodeFrame(encoded, frame).orElse(null);
        }
        if (PngDecoder.isPng(encoded)) {
            return PngDecoder.decodeFrame(encoded, frame).orElse(null);
        }
        int[] size = new int[2];
        if (encoded.length == 0 || jebol_bridge_decode_image(Address.ofData(encoded), encoded.length, frame,
                Address.ofData(size)) != 1) {
            return null;
        }
        byte[] rgba = new byte[size[0] * size[1] * CHANNELS];
        return takeCoded(rgba) ? new Pixels(size[0], size[1], rgba) : null;
    }

    @Override
    public byte[] encode(Pixels image, String type) {
        refuseWithoutCodec();
        String format = type.toLowerCase(Locale.ROOT);
        if (format.equals(WRITTEN_AS_BITMAP)) {
            return BitmapWriter.encode32BitBitmap(image);
        }
        if (format.equals(WRITTEN_AS_GIF)) {
            return GifEncoder.encode(image);
        }
        String hostType = ENCODED_BY_THE_HOST.get(format);
        if (hostType == null || image.wide() == 0 || image.high() == 0) {
            return null;
        }
        byte[] named = hostType.getBytes(StandardCharsets.US_ASCII);
        int length = jebol_bridge_encode_image(Address.ofData(image.rgba()), image.wide(), image.high(),
                Address.ofData(named), named.length);
        if (length <= 0) {
            return null;
        }
        byte[] encoded = new byte[length];
        return takeCoded(encoded) ? encoded : null;
    }

    private static boolean takeCoded(byte[] into) {
        return jebol_bridge_take_coded(Address.ofData(into), into.length) == 1;
    }

    private static void refuseWithoutCodec() {
        if (jebol_bridge_has_image_codec() != 1) {
            throw Raised.of(EvaluationFailure.FEATURE_NA);
        }
    }

    @Import(name = "jebol_bridge_has_image_codec")
    @Include("jebol_engine.h")
    private static native int jebol_bridge_has_image_codec();

    @Import(name = "jebol_bridge_decode_image")
    @Include("jebol_engine.h")
    private static native int jebol_bridge_decode_image(Address encoded, int length, int frame, Address size);

    @Import(name = "jebol_bridge_encode_image")
    @Include("jebol_engine.h")
    private static native int jebol_bridge_encode_image(Address rgba, int wide, int high, Address type, int typeLength);

    @Import(name = "jebol_bridge_take_coded")
    @Include("jebol_engine.h")
    private static native int jebol_bridge_take_coded(Address out, int capacity);
}
