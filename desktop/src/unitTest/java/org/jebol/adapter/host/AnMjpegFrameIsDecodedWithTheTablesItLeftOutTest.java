package org.jebol.adapter.host;

import org.jebol.domain.host.CameraFrame;
import org.jebol.domain.host.FrameSize;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AnMjpegFrameIsDecodedWithTheTablesItLeftOutTest {

    private static final int DEFINE_HUFFMAN_TABLE = 0xC4;
    private static final int START_OF_SCAN = 0xDA;

    private static byte[] jpegOfFourBars() throws IOException {
        BufferedImage picture = new BufferedImage(64, 16, BufferedImage.TYPE_INT_RGB);
        Graphics2D painter = picture.createGraphics();
        Color[] bars = {Color.WHITE, Color.RED, Color.GREEN, Color.BLUE};
        for (int bar = 0; bar < bars.length; bar++) {
            painter.setColor(bars[bar]);
            painter.fillRect(bar * 16, 0, 16, 16);
        }
        painter.dispose();
        ByteArrayOutputStream written = new ByteArrayOutputStream();
        ImageIO.write(picture, "jpeg", written);
        return written.toByteArray();
    }

    private static byte[] withoutHuffmanTables(byte[] jpeg) {
        ByteArrayOutputStream kept = new ByteArrayOutputStream();
        kept.write(jpeg, 0, 2);
        int at = 2;
        while (at < jpeg.length) {
            int marker = jpeg[at + 1] & 0xFF;
            if (marker == START_OF_SCAN) {
                kept.write(jpeg, at, jpeg.length - at);
                break;
            }
            int length = ((jpeg[at + 2] & 0xFF) << 8) | (jpeg[at + 3] & 0xFF);
            if (marker != DEFINE_HUFFMAN_TABLE) {
                kept.write(jpeg, at, length + 2);
            }
            at += length + 2;
        }
        return kept.toByteArray();
    }

    private static int countMarkers(byte[] jpeg, int marker) {
        int found = 0;
        for (int at = 0; at + 1 < jpeg.length; at++) {
            if ((jpeg[at] & 0xFF) == 0xFF && (jpeg[at + 1] & 0xFF) == marker) {
                found++;
            }
        }
        return found;
    }

    private static int[] centreOfBar(CameraFrame frame, int bar) {
        int pixel = (8 * frame.size().width() + bar * 16 + 8) * 4;
        byte[] bytes = frame.redGreenBlueAlpha();
        return new int[]{bytes[pixel] & 0xFF, bytes[pixel + 1] & 0xFF, bytes[pixel + 2] & 0xFF};
    }

    @Test
    @DisplayName("the fixture really has its Huffman tables taken out")
    void fixtureHasNoTables() throws IOException {
        byte[] whole = jpegOfFourBars();
        assertThat(countMarkers(whole, DEFINE_HUFFMAN_TABLE)).isPositive();
        assertThat(countMarkers(withoutHuffmanTables(whole), DEFINE_HUFFMAN_TABLE)).isZero();
    }

    private static byte[] jpegOfColourNoise() throws IOException {
        BufferedImage picture = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
        Random noise = new Random(42);
        for (int y = 0; y < picture.getHeight(); y++) {
            for (int x = 0; x < picture.getWidth(); x++) {
                picture.setRGB(x, y, noise.nextInt(0x1000000));
            }
        }
        ByteArrayOutputStream written = new ByteArrayOutputStream();
        ImageIO.write(picture, "jpeg", written);
        return written.toByteArray();
    }

    @Test
    @DisplayName("the standard tables put back read every pixel as the frame's own tables did")
    void standardTablesReadEveryCode() throws IOException {
        byte[] whole = jpegOfColourNoise();
        byte[] stripped = withoutHuffmanTables(whole);
        assertThat(MjpegFrames.decodeOrSkip(stripped, stripped.length).orElseThrow().redGreenBlueAlpha())
                .isEqualTo(MjpegFrames.decodeOrSkip(whole, whole.length).orElseThrow().redGreenBlueAlpha());
    }

    @Test
    @DisplayName("a frame without Huffman tables decodes, given the standard ones a camera leaves out")
    void tablesPutBack() throws IOException {
        byte[] stripped = withoutHuffmanTables(jpegOfFourBars());
        CameraFrame frame = MjpegFrames.decodeOrSkip(stripped, stripped.length).orElseThrow();
        assertThat(frame.size()).isEqualTo(new FrameSize(64, 16));
        int[][] expected = {{255, 255, 255}, {255, 0, 0}, {0, 255, 0}, {0, 0, 255}};
        for (int bar = 0; bar < expected.length; bar++) {
            int[] seen = centreOfBar(frame, bar);
            for (int channel = 0; channel < 3; channel++) {
                assertThat(seen[channel]).as("bar %d channel %d", bar, channel)
                        .isCloseTo(expected[bar][channel], within(12));
            }
        }
    }

    @Test
    @DisplayName("a frame that keeps its own tables decodes as it is")
    void ownTablesKept() throws IOException {
        byte[] whole = jpegOfFourBars();
        assertThat(MjpegFrames.decodeOrSkip(whole, whole.length).orElseThrow().size())
                .isEqualTo(new FrameSize(64, 16));
    }

    @Test
    @DisplayName("only the bytes the camera used are read, the rest of its buffer ignored")
    void onlyUsedBytes() throws IOException {
        byte[] stripped = withoutHuffmanTables(jpegOfFourBars());
        byte[] buffer = Arrays.copyOf(stripped, stripped.length + 4096);
        Arrays.fill(buffer, stripped.length, buffer.length, (byte) 0x5A);
        assertThat(MjpegFrames.decodeOrSkip(buffer, stripped.length).orElseThrow().size())
                .isEqualTo(new FrameSize(64, 16));
    }

    @Test
    @DisplayName("bytes that are no picture are no frame")
    void notAPicture() {
        assertThat(MjpegFrames.decodeOrSkip(new byte[]{1, 2, 3}, 3)).isEmpty();
    }
}
