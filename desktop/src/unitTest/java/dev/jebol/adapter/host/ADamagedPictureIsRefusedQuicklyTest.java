package dev.jebol.adapter.host;

import dev.jebol.domain.host.ImagePort.Pixels;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.assertj.core.api.Assertions.assertThat;

class ADamagedPictureIsRefusedQuicklyTest {

    private static final Pixels TWO_PIXELS = new Pixels(2, 1, new byte[] {1, 2, 3, -1, 4, 5, 6, -1});
    private static final int BYTES_FOR_EACH_TIFF_ENTRY = 12;
    private static final int BITMAP_WIDTH_AT = 18;
    private static final int BITMAP_HEIGHT_AT = 22;

    private static byte[] tiffWhosePageIsFollowedByItself() {
        byte[] encoded = new JavaImage().encode(TWO_PIXELS, "tiff");
        ByteBuffer tiff = ByteBuffer.wrap(encoded)
                .order(encoded[0] == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        int page = tiff.getInt(4);
        int entries = tiff.getShort(page);
        tiff.putInt(page + 2 + entries * BYTES_FOR_EACH_TIFF_ENTRY, page);
        return encoded;
    }

    @Test
    @Timeout(20)
    @DisplayName("a TIFF whose list of pages loops is read without counting them")
    void readsATiffWhosePagesLoop() {
        Pixels read = new JavaImage().decode(tiffWhosePageIsFollowedByItself(), "", 1);

        assertThat(read.rgba()).isEqualTo(TWO_PIXELS.rgba());
    }

    @Test
    @DisplayName("a page past the last is not a picture")
    void refusesAPagePastTheLast() {
        for (String type : new String[] {"tiff", "png", "bmp", "jpeg", "gif"}) {
            byte[] encoded = new JavaImage().encode(TWO_PIXELS, type);

            assertThat(new JavaImage().decode(encoded, "", 1)).as(type).isNotNull();
            assertThat(new JavaImage().decode(encoded, "", 2)).as(type).isNull();
            assertThat(new JavaImage().decode(encoded, "", 0)).as(type).isNull();
        }
    }

    @Test
    @DisplayName("a bitmap stating more pixels than an array holds is not a picture")
    void refusesABitmapTooBigForAnArray() {
        byte[] encoded = new JavaImage().encode(TWO_PIXELS, "bmp");
        ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(BITMAP_WIDTH_AT, 60_000).putInt(BITMAP_HEIGHT_AT, 60_000);

        assertThat(new JavaImage().decode(encoded, "", 1)).isNull();
    }
}
