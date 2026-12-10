package org.jebol.adapter.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AnOnvifCameraStreamsUncompressedH264Test {

    private static final int FRAGMENT_HEADER = 2;
    private static final int FIRST = 0x80;
    private static final int LAST = 0x40;

    @Test
    @DisplayName("the parameter sets are the bytes GStreamer decoded and Windows' frame server paired with")
    void parameterSets() {
        Base64.Encoder base64 = Base64.getEncoder();
        assertThat(base64.encodeToString(ColourBarsInH264.SEQUENCE_PARAMETERS))
                .isEqualTo("Z0LAHtoFB+hAAAADAEAAAAUh");
        assertThat(base64.encodeToString(ColourBarsInH264.PICTURE_PARAMETERS)).isEqualTo("aM48gA==");
    }

    @Test
    @DisplayName("a picture is one instant-refresh unit of 300 PCM macroblocks, 384 samples each")
    void picture() {
        byte[] picture = ColourBarsInH264.picture(0);
        assertThat(picture[0]).isEqualTo((byte) 0x65);
        assertThat(picture.length).isBetween(300 * 384, 300 * 384 + 1024);
        assertThat(ColourBarsInH264.picture(1)).isNotEqualTo(picture);
    }

    @Test
    @DisplayName("each picture is sent after both parameter sets, in fragments that rebuild it exactly")
    void fragmentsRebuildThePicture() {
        byte[] picture = ColourBarsInH264.picture(0);
        List<byte[]> payloads = ColourBarsInH264.payloads(picture);

        assertThat(payloads.get(0)).isEqualTo(ColourBarsInH264.SEQUENCE_PARAMETERS);
        assertThat(payloads.get(1)).isEqualTo(ColourBarsInH264.PICTURE_PARAMETERS);
        List<byte[]> fragments = payloads.subList(2, payloads.size());
        assertThat(fragments).allSatisfy(fragment -> {
            assertThat(fragment.length).isLessThanOrEqualTo(ColourBarsInH264.MOST_PER_PAYLOAD + FRAGMENT_HEADER);
            assertThat(fragment[0]).isEqualTo((byte) 0x7C);
        });
        assertThat(fragments.getFirst()[1] & (FIRST | LAST)).isEqualTo(FIRST);
        assertThat(fragments.getLast()[1] & (FIRST | LAST)).isEqualTo(LAST);
        assertThat(fragments.subList(1, fragments.size() - 1)).allSatisfy(fragment ->
                assertThat(fragment[1] & (FIRST | LAST)).isZero());
        assertThat(rebuild(picture[0], fragments)).isEqualTo(picture);
    }

    @Test
    @DisplayName("a unit that fits one fragment is sent as one fragment both first and last, and one byte more makes two")
    void fragmentBoundary() {
        byte[] fitsOne = new byte[ColourBarsInH264.MOST_PER_PAYLOAD + 1];
        fitsOne[0] = 0x65;
        List<byte[]> one = ColourBarsInH264.payloads(fitsOne);
        assertThat(one).hasSize(3);
        assertThat(one.get(2)[1] & (FIRST | LAST)).isEqualTo(FIRST | LAST);

        byte[] needsTwo = new byte[ColourBarsInH264.MOST_PER_PAYLOAD + 2];
        needsTwo[0] = 0x65;
        List<byte[]> two = ColourBarsInH264.payloads(needsTwo);
        assertThat(two).hasSize(4);
        assertThat(two.get(3)).hasSize(FRAGMENT_HEADER + 1);
        assertThat(rebuild(needsTwo[0], two.subList(2, 4))).isEqualTo(needsTwo);
    }

    @Test
    @DisplayName("two zero bytes before a byte of three or less gain a prevention byte, and before four they do not")
    void emulationPrevention() {
        assertThat(ColourBarsInH264.unit(0x65, new byte[] {0, 0, 1})).containsExactly(0x65, 0, 0, 3, 1);
        assertThat(ColourBarsInH264.unit(0x65, new byte[] {0, 0, 3})).containsExactly(0x65, 0, 0, 3, 3);
        assertThat(ColourBarsInH264.unit(0x65, new byte[] {0, 0, 4})).containsExactly(0x65, 0, 0, 4);
        assertThat(ColourBarsInH264.unit(0x65, new byte[] {0, 0, 0, 0})).containsExactly(0x65, 0, 0, 3, 0, 0);
    }

    @Test
    @DisplayName("the bars are in studio range: white is 235, black 16, and no sample is zero")
    void studioRange() {
        assertThat(ColourBarsInH264.toStudioYuv(new int[] {255, 255, 255})).containsExactly(235, 128, 128);
        assertThat(ColourBarsInH264.toStudioYuv(new int[] {0, 0, 0})).containsExactly(16, 128, 128);
        for (int[] bar : ColourBarsInH264.BARS) {
            assertThat(Arrays.stream(ColourBarsInH264.toStudioYuv(bar)).boxed().toList())
                    .allSatisfy(sample -> assertThat(sample).isBetween(1, 255));
        }
    }

    private static byte[] rebuild(byte header, List<byte[]> fragments) {
        ByteArrayOutputStream rebuilt = new ByteArrayOutputStream();
        rebuilt.write(header);
        fragments.forEach(fragment -> rebuilt.write(fragment, FRAGMENT_HEADER, fragment.length - FRAGMENT_HEADER));
        return rebuilt.toByteArray();
    }
}
