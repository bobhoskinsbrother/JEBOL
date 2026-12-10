package org.jebol.adapter.web;

import org.jebol.application.ColourBars;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ChromesFakeCamera {

    public static final ColourBars BARS = new ColourBars(640, 480);

    private static final int FRAMES = 2;

    private static Path written;

    private ChromesFakeCamera() {
    }

    static synchronized Path writeBarsVideo() {
        if (written == null) {
            written = writeY4m();
        }
        return written;
    }

    private static Path writeY4m() {
        try {
            Path file = Files.createTempFile("jebol-fake-camera", ".y4m");
            file.toFile().deleteOnExit();
            ByteArrayOutputStream video = new ByteArrayOutputStream();
            video.writeBytes("YUV4MPEG2 W%d H%d F30:1 Ip A1:1 C420\n"
                    .formatted(BARS.width(), BARS.height()).getBytes(StandardCharsets.US_ASCII));
            byte[] frame = BARS.asI420();
            for (int each = 0; each < FRAMES; each++) {
                video.writeBytes("FRAME\n".getBytes(StandardCharsets.US_ASCII));
                video.writeBytes(frame);
            }
            Files.write(file, video.toByteArray());
            return file;
        } catch (IOException unwritable) {
            throw new UncheckedIOException(unwritable);
        }
    }
}
