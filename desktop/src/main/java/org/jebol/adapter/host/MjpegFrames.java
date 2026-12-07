package org.jebol.adapter.host;

import org.jebol.domain.host.CameraFrame;
import org.jebol.domain.host.FrameSize;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Optional;

final class MjpegFrames {

    private MjpegFrames() {
    }

    static Optional<CameraFrame> decodeOrSkip(byte[] buffer, int used) {
        try {
            BufferedImage picture = ImageIO.read(new ByteArrayInputStream(buffer, 0, used));
            return Optional.ofNullable(picture).map(MjpegFrames::convertToFrame);
        } catch (IOException | RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    private static CameraFrame convertToFrame(BufferedImage picture) {
        int width = picture.getWidth();
        int height = picture.getHeight();
        int[] packed = picture.getRGB(0, 0, width, height, null, 0, width);
        byte[] pixels = new byte[packed.length * 4];
        for (int pixel = 0; pixel < packed.length; pixel++) {
            int colour = packed[pixel];
            pixels[pixel * 4] = (byte) (colour >> 16);
            pixels[pixel * 4 + 1] = (byte) (colour >> 8);
            pixels[pixel * 4 + 2] = (byte) colour;
            pixels[pixel * 4 + 3] = (byte) 0xFF;
        }
        return new CameraFrame(new FrameSize(width, height), pixels);
    }
}
