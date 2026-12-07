package org.jebol.adapter.host;

import org.jebol.application.ColourBars;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

public final class ALoopbackCamera implements AutoCloseable {

    public static final Path DEVICE = Path.of("/dev/video42");
    public static final String LABEL = "JEBOL test camera";

    private static final long VIDIOC_S_FMT = 0xC0D05605L;
    private static final int BUF_TYPE_VIDEO_OUTPUT = 2;
    private static final int PIX_FMT_YUYV = 0x56595559;
    private static final int FIELD_NONE = 1;
    private static final int FORMAT_BYTES = 208;
    private static final long FORMAT_WIDTH_AT = 8;
    private static final long FORMAT_HEIGHT_AT = 12;
    private static final long FORMAT_PIXELFORMAT_AT = 16;
    private static final long FORMAT_FIELD_AT = 20;
    private static final long FORMAT_BYTESPERLINE_AT = 24;
    private static final long FORMAT_SIZEIMAGE_AT = 28;
    private static final Duration FRAME_INTERVAL = Duration.ofMillis(33);

    private final int descriptor;
    private final Thread writing;
    private final CountDownLatch firstWritten = new CountDownLatch(1);
    private volatile boolean running = true;

    private ALoopbackCamera(int descriptor, byte[] frame) {
        this.descriptor = descriptor;
        this.writing = Thread.ofPlatform().daemon().name("jebol-loopback-camera").start(() -> {
            while (running) {
                LinuxLibc.writeAll(descriptor, frame);
                firstWritten.countDown();
                LockSupport.parkNanos(FRAME_INTERVAL.toNanos());
            }
        });
    }

    public static ALoopbackCamera startShowing(ColourBars picture) throws InterruptedException {
        if (!Files.exists(DEVICE)) {
            throw new IllegalStateException(DEVICE + " is not there: run scripts/setup-machine.sh, which loads "
                    + "v4l2loopback as the camera the tests write into");
        }
        int descriptor = LinuxLibc.open(DEVICE.toString(), LinuxLibc.O_RDWR | LinuxLibc.O_CLOEXEC);
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment format = arena.allocate(FORMAT_BYTES);
            format.set(ValueLayout.JAVA_INT, 0, BUF_TYPE_VIDEO_OUTPUT);
            format.set(ValueLayout.JAVA_INT, FORMAT_WIDTH_AT, picture.width());
            format.set(ValueLayout.JAVA_INT, FORMAT_HEIGHT_AT, picture.height());
            format.set(ValueLayout.JAVA_INT, FORMAT_PIXELFORMAT_AT, PIX_FMT_YUYV);
            format.set(ValueLayout.JAVA_INT, FORMAT_FIELD_AT, FIELD_NONE);
            format.set(ValueLayout.JAVA_INT, FORMAT_BYTESPERLINE_AT, picture.width() * 2);
            format.set(ValueLayout.JAVA_INT, FORMAT_SIZEIMAGE_AT, picture.width() * picture.height() * 2);
            LinuxLibc.ioctl(descriptor, VIDIOC_S_FMT, format);
        } catch (RuntimeException refused) {
            LinuxLibc.close(descriptor);
            throw refused;
        }
        ALoopbackCamera camera = new ALoopbackCamera(descriptor, picture.asYuyv());
        if (!camera.firstWritten.await(10, TimeUnit.SECONDS)) {
            camera.close();
            throw new IllegalStateException("the loopback camera took no frame in ten seconds");
        }
        return camera;
    }

    @Override
    public void close() {
        running = false;
        try {
            writing.join();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        LinuxLibc.close(descriptor);
    }
}
