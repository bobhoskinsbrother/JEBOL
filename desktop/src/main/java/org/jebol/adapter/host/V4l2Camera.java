package org.jebol.adapter.host;

import org.jebol.domain.host.CameraDevice;
import org.jebol.domain.host.CameraFacing;
import org.jebol.domain.host.CameraFrame;
import org.jebol.domain.host.CameraFrames;
import org.jebol.domain.host.CameraMode;
import org.jebol.domain.host.CameraPort;
import org.jebol.domain.host.CameraRequest;
import org.jebol.domain.host.CameraStream;
import org.jebol.domain.host.FramePixels;
import org.jebol.domain.host.FrameSize;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class V4l2Camera implements CameraPort {

    private static final long VIDIOC_QUERYCAP = 0x80685600L;
    private static final long VIDIOC_ENUM_FMT = 0xC0405602L;
    private static final long VIDIOC_G_FMT = 0xC0D05604L;
    private static final long VIDIOC_S_FMT = 0xC0D05605L;
    private static final long VIDIOC_REQBUFS = 0xC0145608L;
    private static final long VIDIOC_QUERYBUF = 0xC0585609L;
    private static final long VIDIOC_QBUF = 0xC058560FL;
    private static final long VIDIOC_DQBUF = 0xC0585611L;
    private static final long VIDIOC_STREAMON = 0x40045612L;
    private static final long VIDIOC_STREAMOFF = 0x40045613L;
    private static final long VIDIOC_G_PARM = 0xC0CC5615L;
    private static final long VIDIOC_S_PARM = 0xC0CC5616L;
    private static final long VIDIOC_ENUM_FRAMESIZES = 0xC02C564AL;
    private static final long VIDIOC_ENUM_FRAMEINTERVALS = 0xC034564BL;

    private static final int CAP_VIDEO_CAPTURE = 0x1;
    private static final int CAP_STREAMING = 0x04000000;
    private static final int CAP_DEVICE_CAPS = 0x80000000;
    private static final int BUF_TYPE_VIDEO_CAPTURE = 1;
    private static final int MEMORY_MMAP = 1;
    private static final int PIX_FMT_YUYV = 0x56595559;
    private static final int PIX_FMT_MJPEG = 0x47504A4D;
    private static final int PIX_FMT_JPEG = 0x4745504A;
    private static final int FIELD_NONE = 1;
    private static final int FRMSIZE_TYPE_DISCRETE = 1;
    private static final int FRMIVAL_TYPE_DISCRETE = 1;

    private static final int CAPABILITY_BYTES = 104;
    private static final long CAPABILITY_CARD_AT = 16;
    private static final int CAPABILITY_CARD_BYTES = 32;
    private static final long CAPABILITY_CAPABILITIES_AT = 84;
    private static final long CAPABILITY_DEVICE_CAPS_AT = 88;
    private static final int FMTDESC_BYTES = 64;
    private static final long FMTDESC_TYPE_AT = 4;
    private static final long FMTDESC_PIXELFORMAT_AT = 44;
    private static final int FORMAT_BYTES = 208;
    private static final long FORMAT_WIDTH_AT = 8;
    private static final long FORMAT_HEIGHT_AT = 12;
    private static final long FORMAT_PIXELFORMAT_AT = 16;
    private static final long FORMAT_FIELD_AT = 20;
    private static final long FORMAT_BYTESPERLINE_AT = 24;
    private static final int REQUESTBUFFERS_BYTES = 20;
    private static final long REQUESTBUFFERS_TYPE_AT = 4;
    private static final long REQUESTBUFFERS_MEMORY_AT = 8;
    private static final int BUFFER_BYTES = 88;
    private static final long BUFFER_TYPE_AT = 4;
    private static final long BUFFER_BYTESUSED_AT = 8;
    private static final long BUFFER_MEMORY_AT = 60;
    private static final long BUFFER_OFFSET_AT = 64;
    private static final long BUFFER_LENGTH_AT = 72;
    private static final int STREAMPARM_BYTES = 204;
    private static final long STREAMPARM_NUMERATOR_AT = 12;
    private static final long STREAMPARM_DENOMINATOR_AT = 16;
    private static final int FRMSIZEENUM_BYTES = 44;
    private static final long FRMSIZEENUM_PIXEL_FORMAT_AT = 4;
    private static final long FRMSIZEENUM_TYPE_AT = 8;
    private static final long FRMSIZEENUM_WIDTH_AT = 12;
    private static final long FRMSIZEENUM_HEIGHT_AT = 16;
    private static final long FRMSIZEENUM_MAX_WIDTH_AT = 16;
    private static final long FRMSIZEENUM_MAX_HEIGHT_AT = 28;
    private static final int FRMIVALENUM_BYTES = 52;
    private static final long FRMIVALENUM_PIXEL_FORMAT_AT = 4;
    private static final long FRMIVALENUM_WIDTH_AT = 8;
    private static final long FRMIVALENUM_HEIGHT_AT = 12;
    private static final long FRMIVALENUM_TYPE_AT = 16;
    private static final long FRMIVALENUM_NUMERATOR_AT = 20;
    private static final long FRMIVALENUM_DENOMINATOR_AT = 24;

    private static final int BUFFERS = 4;
    private static final int POLL_MILLISECONDS = 200;
    private static final double RATE_WHEN_UNSAID = 30;
    private static final Pattern VIDEO_NODE = Pattern.compile("video(\\d+)");
    private static final String MAIN_NODE_INDEX = "0";

    private record Node(int number, Path path) {
    }

    private record ListedCamera(CameraDevice device, Path path) {
    }

    private record Format(CameraMode mode, int pixelFormat) {
    }

    private final Path devices;
    private final Path sysfs;

    public V4l2Camera() {
        this(Path.of("/dev"), Path.of("/sys/class/video4linux"));
    }

    V4l2Camera(Path devices, Path sysfs) {
        this.devices = devices;
        this.sysfs = sysfs;
    }

    @Override
    public List<CameraDevice> cameras() {
        return listCameras().stream().map(ListedCamera::device).toList();
    }

    @Override
    public CameraStream open(CameraRequest asked, CameraFrames frames) {
        List<ListedCamera> listed = listCameras();
        if (listed.isEmpty()) {
            throw new Unreachable(NO_CAMERA);
        }
        CameraDevice chosen = asked.choose(listed.stream().map(ListedCamera::device).toList())
                .orElseThrow(NoSuchCamera::new);
        Path path = listed.stream().filter(camera -> camera.device().equals(chosen)).findFirst().orElseThrow().path();
        int descriptor = openNode(path);
        try {
            return Streaming.start(descriptor, chosen, chooseFormat(descriptor, asked), frames);
        } catch (RuntimeException failed) {
            LinuxLibc.close(descriptor);
            throw failed;
        }
    }

    static RuntimeException translateErrno(int errno) {
        return switch (errno) {
            case LinuxLibc.EACCES, LinuxLibc.EPERM -> new RefusedByUser();
            case LinuxLibc.EBUSY -> new InUse();
            case LinuxLibc.ENOENT, LinuxLibc.ENODEV, LinuxLibc.ENXIO -> new NoSuchCamera();
            default -> new Unreachable("the camera failed with errno " + errno);
        };
    }

    private static int openNode(Path path) {
        try {
            return LinuxLibc.open(path.toString(), LinuxLibc.O_RDWR | LinuxLibc.O_NONBLOCK | LinuxLibc.O_CLOEXEC);
        } catch (LinuxLibc.Failed failed) {
            throw translateErrno(failed.errno());
        }
    }

    private List<ListedCamera> listCameras() {
        List<ListedCamera> listed = new ArrayList<>();
        for (Node node : listVideoNodes()) {
            readCaptureName(node).ifPresent(name ->
                    listed.add(new ListedCamera(new CameraDevice(listed.size() + 1, name, CameraFacing.EXTERNAL),
                            node.path())));
        }
        return listed;
    }

    private List<Node> listVideoNodes() {
        if (!Files.isDirectory(devices)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(devices)) {
            return entries.<Node>mapMulti((entry, into) -> {
                        Matcher named = VIDEO_NODE.matcher(entry.getFileName().toString());
                        if (named.matches()) {
                            into.accept(new Node(Integer.parseInt(named.group(1)), entry));
                        }
                    })
                    .sorted(Comparator.comparingInt(Node::number))
                    .toList();
        } catch (IOException unreadable) {
            return List.of();
        }
    }

    private Optional<String> readCaptureName(Node node) {
        int descriptor;
        try {
            descriptor = LinuxLibc.open(node.path().toString(),
                    LinuxLibc.O_RDWR | LinuxLibc.O_NONBLOCK | LinuxLibc.O_CLOEXEC);
        } catch (LinuxLibc.Failed failed) {
            return failed.errno() == LinuxLibc.EACCES || failed.errno() == LinuxLibc.EPERM
                    ? readSysfsName(node)
                    : Optional.empty();
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment capability = arena.allocate(CAPABILITY_BYTES);
            LinuxLibc.ioctl(descriptor, VIDIOC_QUERYCAP, capability);
            int capabilities = capability.get(ValueLayout.JAVA_INT, CAPABILITY_CAPABILITIES_AT);
            int device = (capabilities & CAP_DEVICE_CAPS) != 0
                    ? capability.get(ValueLayout.JAVA_INT, CAPABILITY_DEVICE_CAPS_AT)
                    : capabilities;
            if ((device & CAP_VIDEO_CAPTURE) == 0 || (device & CAP_STREAMING) == 0) {
                return Optional.empty();
            }
            return Optional.of(readCString(capability.asSlice(CAPABILITY_CARD_AT, CAPABILITY_CARD_BYTES)));
        } catch (LinuxLibc.Failed failed) {
            return Optional.empty();
        } finally {
            LinuxLibc.close(descriptor);
        }
    }

    private Optional<String> readSysfsName(Node node) {
        Path described = sysfs.resolve(node.path().getFileName());
        try {
            if (!Files.readString(described.resolve("index")).strip().equals(MAIN_NODE_INDEX)) {
                return Optional.empty();
            }
            return Optional.of(Files.readString(described.resolve("name")).strip());
        } catch (IOException unreadable) {
            return Optional.empty();
        }
    }

    private static String readCString(MemorySegment field) {
        byte[] bytes = field.toArray(ValueLayout.JAVA_BYTE);
        int end = 0;
        while (end < bytes.length && bytes[end] != 0) {
            end++;
        }
        return new String(bytes, 0, end, StandardCharsets.UTF_8).strip();
    }

    private static Format chooseFormat(int descriptor, CameraRequest asked) {
        List<Format> formats = listFormats(descriptor);
        if (formats.isEmpty()) {
            throw new Unreachable("the camera offers no picture this machine can read");
        }
        CameraMode mode = CameraMode.chooseNearest(formats.stream().map(Format::mode).distinct().toList(), asked);
        return formats.stream()
                .filter(format -> format.mode().equals(mode))
                .min(Comparator.comparingInt(format -> format.pixelFormat() == PIX_FMT_YUYV ? 0 : 1))
                .orElseThrow();
    }

    private static List<Format> listFormats(int descriptor) {
        Map<Format, Boolean> formats = new LinkedHashMap<>();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment description = arena.allocate(FMTDESC_BYTES);
            for (int index = 0; ; index++) {
                description.fill((byte) 0);
                description.set(ValueLayout.JAVA_INT, 0, index);
                description.set(ValueLayout.JAVA_INT, FMTDESC_TYPE_AT, BUF_TYPE_VIDEO_CAPTURE);
                if (!tryIoctl(descriptor, VIDIOC_ENUM_FMT, description)) {
                    break;
                }
                int pixelFormat = description.get(ValueLayout.JAVA_INT, FMTDESC_PIXELFORMAT_AT);
                if (isReadable(pixelFormat)) {
                    for (FrameSize size : listSizes(descriptor, pixelFormat, arena)) {
                        for (double rate : listRates(descriptor, pixelFormat, size, arena)) {
                            formats.put(new Format(new CameraMode(size, rate), pixelFormat), true);
                        }
                    }
                }
            }
        }
        return List.copyOf(formats.keySet());
    }

    private static boolean isReadable(int pixelFormat) {
        return pixelFormat == PIX_FMT_YUYV || pixelFormat == PIX_FMT_MJPEG || pixelFormat == PIX_FMT_JPEG;
    }

    private static List<FrameSize> listSizes(int descriptor, int pixelFormat, Arena arena) {
        List<FrameSize> sizes = new ArrayList<>();
        MemorySegment size = arena.allocate(FRMSIZEENUM_BYTES);
        for (int index = 0; ; index++) {
            size.fill((byte) 0);
            size.set(ValueLayout.JAVA_INT, 0, index);
            size.set(ValueLayout.JAVA_INT, FRMSIZEENUM_PIXEL_FORMAT_AT, pixelFormat);
            if (!tryIoctl(descriptor, VIDIOC_ENUM_FRAMESIZES, size)) {
                break;
            }
            if (size.get(ValueLayout.JAVA_INT, FRMSIZEENUM_TYPE_AT) == FRMSIZE_TYPE_DISCRETE) {
                sizes.add(new FrameSize(size.get(ValueLayout.JAVA_INT, FRMSIZEENUM_WIDTH_AT),
                        size.get(ValueLayout.JAVA_INT, FRMSIZEENUM_HEIGHT_AT)));
            } else {
                sizes.add(new FrameSize(size.get(ValueLayout.JAVA_INT, FRMSIZEENUM_MAX_WIDTH_AT),
                        size.get(ValueLayout.JAVA_INT, FRMSIZEENUM_MAX_HEIGHT_AT)));
                break;
            }
        }
        if (sizes.isEmpty()) {
            sizes.add(readCurrentSize(descriptor, arena));
        }
        return sizes;
    }

    private static FrameSize readCurrentSize(int descriptor, Arena arena) {
        MemorySegment format = arena.allocate(FORMAT_BYTES);
        format.set(ValueLayout.JAVA_INT, 0, BUF_TYPE_VIDEO_CAPTURE);
        LinuxLibc.ioctl(descriptor, VIDIOC_G_FMT, format);
        return new FrameSize(format.get(ValueLayout.JAVA_INT, FORMAT_WIDTH_AT),
                format.get(ValueLayout.JAVA_INT, FORMAT_HEIGHT_AT));
    }

    private static List<Double> listRates(int descriptor, int pixelFormat, FrameSize size, Arena arena) {
        List<Double> rates = new ArrayList<>();
        MemorySegment interval = arena.allocate(FRMIVALENUM_BYTES);
        for (int index = 0; ; index++) {
            interval.fill((byte) 0);
            interval.set(ValueLayout.JAVA_INT, 0, index);
            interval.set(ValueLayout.JAVA_INT, FRMIVALENUM_PIXEL_FORMAT_AT, pixelFormat);
            interval.set(ValueLayout.JAVA_INT, FRMIVALENUM_WIDTH_AT, size.width());
            interval.set(ValueLayout.JAVA_INT, FRMIVALENUM_HEIGHT_AT, size.height());
            if (!tryIoctl(descriptor, VIDIOC_ENUM_FRAMEINTERVALS, interval)
                    || interval.get(ValueLayout.JAVA_INT, FRMIVALENUM_TYPE_AT) != FRMIVAL_TYPE_DISCRETE) {
                break;
            }
            int numerator = interval.get(ValueLayout.JAVA_INT, FRMIVALENUM_NUMERATOR_AT);
            int denominator = interval.get(ValueLayout.JAVA_INT, FRMIVALENUM_DENOMINATOR_AT);
            if (numerator > 0) {
                rates.add((double) denominator / numerator);
            }
        }
        if (rates.isEmpty()) {
            rates.add(RATE_WHEN_UNSAID);
        }
        return rates;
    }

    private static boolean tryIoctl(int descriptor, long request, MemorySegment argument) {
        try {
            LinuxLibc.ioctl(descriptor, request, argument);
            return true;
        } catch (LinuxLibc.Failed refused) {
            return false;
        }
    }

    private static final class Streaming implements CameraStream {

        private final int descriptor;
        private final CameraDevice camera;
        private final CameraMode mode;
        private final List<MemorySegment> buffers;
        private final Thread reading;
        private volatile boolean running = true;
        private boolean stopped;

        private Streaming(int descriptor, CameraDevice camera, CameraMode mode, List<MemorySegment> buffers,
                          int pixelFormat, int bytesPerLine, CameraFrames frames) {
            this.descriptor = descriptor;
            this.camera = camera;
            this.mode = mode;
            this.buffers = buffers;
            this.reading = Thread.ofPlatform().daemon().name("jebol-camera-" + camera.id())
                    .unstarted(() -> readFrames(pixelFormat, bytesPerLine, frames));
        }

        static Streaming start(int descriptor, CameraDevice camera, Format chosen, CameraFrames frames) {
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment format = arena.allocate(FORMAT_BYTES);
                format.set(ValueLayout.JAVA_INT, 0, BUF_TYPE_VIDEO_CAPTURE);
                format.set(ValueLayout.JAVA_INT, FORMAT_WIDTH_AT, chosen.mode().size().width());
                format.set(ValueLayout.JAVA_INT, FORMAT_HEIGHT_AT, chosen.mode().size().height());
                format.set(ValueLayout.JAVA_INT, FORMAT_PIXELFORMAT_AT, chosen.pixelFormat());
                format.set(ValueLayout.JAVA_INT, FORMAT_FIELD_AT, FIELD_NONE);
                ioctlOrRefuse(descriptor, VIDIOC_S_FMT, format);
                FrameSize given = new FrameSize(format.get(ValueLayout.JAVA_INT, FORMAT_WIDTH_AT),
                        format.get(ValueLayout.JAVA_INT, FORMAT_HEIGHT_AT));
                int pixelFormat = format.get(ValueLayout.JAVA_INT, FORMAT_PIXELFORMAT_AT);
                int bytesPerLine = format.get(ValueLayout.JAVA_INT, FORMAT_BYTESPERLINE_AT);
                double rate = requestRate(descriptor, chosen.mode().rate(), arena);
                List<MemorySegment> buffers = mapBuffers(descriptor, arena);
                Streaming streaming = new Streaming(descriptor, camera, new CameraMode(given, rate), buffers,
                        pixelFormat, Math.max(bytesPerLine, given.width() * 2), frames);
                MemorySegment type = arena.allocate(ValueLayout.JAVA_INT);
                type.set(ValueLayout.JAVA_INT, 0, BUF_TYPE_VIDEO_CAPTURE);
                ioctlOrRefuse(descriptor, VIDIOC_STREAMON, type);
                streaming.reading.start();
                return streaming;
            }
        }

        private static double requestRate(int descriptor, double wanted, Arena arena) {
            MemorySegment parameters = arena.allocate(STREAMPARM_BYTES);
            parameters.set(ValueLayout.JAVA_INT, 0, BUF_TYPE_VIDEO_CAPTURE);
            int denominator = (int) Math.round(wanted * 1000);
            parameters.set(ValueLayout.JAVA_INT, STREAMPARM_NUMERATOR_AT, 1000);
            parameters.set(ValueLayout.JAVA_INT, STREAMPARM_DENOMINATOR_AT, denominator);
            if (!tryIoctl(descriptor, VIDIOC_S_PARM, parameters) && !tryIoctl(descriptor, VIDIOC_G_PARM, parameters)) {
                return wanted;
            }
            int numerator = parameters.get(ValueLayout.JAVA_INT, STREAMPARM_NUMERATOR_AT);
            int given = parameters.get(ValueLayout.JAVA_INT, STREAMPARM_DENOMINATOR_AT);
            return numerator > 0 && given > 0 ? (double) given / numerator : wanted;
        }

        private static List<MemorySegment> mapBuffers(int descriptor, Arena arena) {
            MemorySegment request = arena.allocate(REQUESTBUFFERS_BYTES);
            request.set(ValueLayout.JAVA_INT, 0, BUFFERS);
            request.set(ValueLayout.JAVA_INT, REQUESTBUFFERS_TYPE_AT, BUF_TYPE_VIDEO_CAPTURE);
            request.set(ValueLayout.JAVA_INT, REQUESTBUFFERS_MEMORY_AT, MEMORY_MMAP);
            ioctlOrRefuse(descriptor, VIDIOC_REQBUFS, request);
            int count = request.get(ValueLayout.JAVA_INT, 0);
            List<MemorySegment> mapped = new ArrayList<>();
            MemorySegment buffer = arena.allocate(BUFFER_BYTES);
            for (int index = 0; index < count; index++) {
                prepareBuffer(buffer, index);
                ioctlOrRefuse(descriptor, VIDIOC_QUERYBUF, buffer);
                mapped.add(LinuxLibc.mapShared(descriptor, Integer.toUnsignedLong(
                                buffer.get(ValueLayout.JAVA_INT, BUFFER_LENGTH_AT)),
                        Integer.toUnsignedLong(buffer.get(ValueLayout.JAVA_INT, BUFFER_OFFSET_AT))));
                prepareBuffer(buffer, index);
                ioctlOrRefuse(descriptor, VIDIOC_QBUF, buffer);
            }
            return mapped;
        }

        private static void prepareBuffer(MemorySegment buffer, int index) {
            buffer.fill((byte) 0);
            buffer.set(ValueLayout.JAVA_INT, 0, index);
            buffer.set(ValueLayout.JAVA_INT, BUFFER_TYPE_AT, BUF_TYPE_VIDEO_CAPTURE);
            buffer.set(ValueLayout.JAVA_INT, BUFFER_MEMORY_AT, MEMORY_MMAP);
        }

        private static void ioctlOrRefuse(int descriptor, long request, MemorySegment argument) {
            try {
                LinuxLibc.ioctl(descriptor, request, argument);
            } catch (LinuxLibc.Failed failed) {
                throw translateErrno(failed.errno());
            }
        }

        private void readFrames(int pixelFormat, int bytesPerLine, CameraFrames frames) {
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment buffer = arena.allocate(BUFFER_BYTES);
                while (running) {
                    if (!LinuxLibc.awaitReadable(descriptor, POLL_MILLISECONDS)) {
                        continue;
                    }
                    prepareBuffer(buffer, 0);
                    try {
                        LinuxLibc.ioctl(descriptor, VIDIOC_DQBUF, buffer);
                    } catch (LinuxLibc.Failed failed) {
                        if (failed.errno() == LinuxLibc.EAGAIN) {
                            continue;
                        }
                        throw failed;
                    }
                    int index = buffer.get(ValueLayout.JAVA_INT, 0);
                    int used = buffer.get(ValueLayout.JAVA_INT, BUFFER_BYTESUSED_AT);
                    byte[] bytes = buffers.get(index).asSlice(0, used).toArray(ValueLayout.JAVA_BYTE);
                    LinuxLibc.ioctl(descriptor, VIDIOC_QBUF, buffer);
                    convertFrame(bytes, pixelFormat, bytesPerLine).ifPresent(frames::arrived);
                }
            } catch (LinuxLibc.Failed lost) {
                if (running) {
                    frames.lost("the camera was unplugged or taken away");
                }
            }
        }

        private Optional<CameraFrame> convertFrame(byte[] bytes, int pixelFormat, int bytesPerLine) {
            FrameSize size = mode.size();
            if (pixelFormat == PIX_FMT_YUYV) {
                return bytes.length < (long) bytesPerLine * size.height()
                        ? Optional.empty()
                        : Optional.of(FramePixels.fromYuyv(bytes, size.width(), size.height(), bytesPerLine));
            }
            return MjpegFrames.decodeOrSkip(bytes, bytes.length);
        }

        @Override
        public CameraDevice camera() {
            return camera;
        }

        @Override
        public CameraMode mode() {
            return mode;
        }

        @Override
        public synchronized void stop() {
            if (stopped) {
                return;
            }
            stopped = true;
            running = false;
            if (Thread.currentThread() != reading) {
                try {
                    reading.join();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment type = arena.allocate(ValueLayout.JAVA_INT);
                type.set(ValueLayout.JAVA_INT, 0, BUF_TYPE_VIDEO_CAPTURE);
                tryIoctl(descriptor, VIDIOC_STREAMOFF, type);
            }
            buffers.forEach(LinuxLibc::unmap);
            LinuxLibc.close(descriptor);
        }
    }
}
