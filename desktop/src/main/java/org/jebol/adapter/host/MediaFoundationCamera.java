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

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@SuppressWarnings("restricted")
public final class MediaFoundationCamera implements CameraPort {

    static final String CONSENT =
            "SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\CapabilityAccessManager\\ConsentStore\\webcam";
    static final String DESKTOP_APPS_CONSENT = CONSENT + "\\NonPackaged";
    private static final String DENY = "Deny";

    private static final UUID SOURCE_TYPE = UUID.fromString("c60ac5fe-252a-478f-a0ef-bc8fa5f7cad3");
    private static final UUID SOURCE_TYPE_VIDEO_CAPTURE = UUID.fromString("8ac3587a-4ae7-42d8-99e0-0a6013eef90f");
    private static final UUID FRIENDLY_NAME = UUID.fromString("60d0e559-52f8-4fa2-bbce-acdb34a8ec01");
    private static final UUID ENABLE_VIDEO_PROCESSING = UUID.fromString("fb394f3d-ccf1-42ee-bbb3-f9b845d5681d");
    private static final UUID MAJOR_TYPE = UUID.fromString("48eba18e-f8c9-4687-bf11-0a74c9f96a8f");
    private static final UUID SUBTYPE = UUID.fromString("f7e34c9a-42e8-4714-b74b-cb29d72c35e5");
    private static final UUID FRAME_SIZE = UUID.fromString("1652c33d-d6b2-4012-b834-72030849a37d");
    private static final UUID FRAME_RATE = UUID.fromString("c459a2e8-3d2c-4e44-b132-fee5156c7bb0");
    private static final UUID DEFAULT_STRIDE = UUID.fromString("644b4e48-1e02-4516-b0eb-c01ca9d49ac6");
    private static final UUID VIDEO = UUID.fromString("73646976-0000-0010-8000-00aa00389b71");
    private static final UUID RGB32 = UUID.fromString("00000016-0000-0010-8000-00aa00389b71");
    private static final UUID MEDIA_SOURCE = UUID.fromString("279a808d-aec7-40c8-9c6b-a6b492c78a66");

    private static final int MF_VERSION = 0x0002_0070;
    private static final int STARTUP_FULL = 0;
    private static final int FIRST_VIDEO_STREAM = 0xFFFF_FFFC;
    private static final int READ_ERROR = 0x1;
    private static final int END_OF_STREAM = 0x2;

    private static final int GET_UINT32 = 7;
    private static final int GET_UINT64 = 8;
    private static final int GET_ALLOCATED_STRING = 13;
    private static final int SET_UINT32 = 21;
    private static final int SET_UINT64 = 22;
    private static final int SET_GUID = 24;
    private static final int ACTIVATE_OBJECT = 33;
    private static final int GET_NATIVE_MEDIA_TYPE = 5;
    private static final int GET_CURRENT_MEDIA_TYPE = 6;
    private static final int SET_CURRENT_MEDIA_TYPE = 7;
    private static final int READ_SAMPLE = 9;
    private static final int CONVERT_TO_CONTIGUOUS_BUFFER = 41;
    private static final int LOCK = 3;
    private static final int UNLOCK = 4;
    private static final int SHUTDOWN = 12;

    private static final int ACCESS_DENIED = 0x80070005;
    private static final int SHARING_VIOLATION = 0x80070020;
    private static final int BUSY = 0x800700AA;
    private static final int HARDWARE_FAILED_TO_STREAM = 0xC00D3704;
    private static final int DEVICE_INVALIDATED = 0xC00D3EA2;
    private static final int NO_MORE_TYPES = 0xC00D36B9;
    private static final int ATTRIBUTE_NOT_FOUND = 0xC00D36E6;

    private static final Linker LINKER = Linker.nativeLinker();
    private final WinRt com = new WinRt();
    private final SymbolLookup mfplat = SymbolLookup.libraryLookup("mfplat", Arena.global());
    private final SymbolLookup mf = SymbolLookup.libraryLookup("mf", Arena.global());
    private final SymbolLookup readwrite = SymbolLookup.libraryLookup("mfreadwrite", Arena.global());
    private final SymbolLookup ole32 = SymbolLookup.libraryLookup("ole32", Arena.global());

    public MediaFoundationCamera() {
        com.enterApartment();
        WinRt.check((int) call(function(mfplat, "MFStartup", ValueLayout.JAVA_INT, ValueLayout.JAVA_INT),
                MF_VERSION, STARTUP_FULL), "starting Media Foundation");
    }

    @Override
    public List<CameraDevice> cameras() {
        List<CameraDevice> cameras = new ArrayList<>();
        enumerate(activates -> {
            for (int at = 0; at < activates.size(); at++) {
                cameras.add(new CameraDevice(at + 1, readName(activates.get(at)).orElse("camera " + (at + 1)),
                        CameraFacing.EXTERNAL));
            }
            return null;
        });
        return cameras;
    }

    @Override
    public CameraStream open(CameraRequest asked, CameraFrames frames) {
        requireSwitchedOn();
        return enumerate(activates -> {
            if (activates.isEmpty()) {
                throw new Unreachable(NO_CAMERA);
            }
            List<CameraDevice> cameras = new ArrayList<>();
            for (int at = 0; at < activates.size(); at++) {
                cameras.add(new CameraDevice(at + 1, readName(activates.get(at)).orElse("camera " + (at + 1)),
                        CameraFacing.EXTERNAL));
            }
            CameraDevice chosen = asked.choose(cameras).orElseThrow(NoSuchCamera::new);
            MemorySegment source = activateSource(activates.get(chosen.id() - 1));
            try {
                return startReading(source, chosen, asked, frames);
            } catch (RuntimeException failed) {
                shutDown(source);
                throw failed;
            }
        });
    }

    static RuntimeException translateFailure(int result, boolean cameraSwitchedOn, String step) {
        return switch (result) {
            case ACCESS_DENIED -> cameraSwitchedOn ? new RefusedByUser() : new Unreachable(NO_CAMERA);
            case SHARING_VIOLATION, BUSY, HARDWARE_FAILED_TO_STREAM -> new InUse();
            case DEVICE_INVALIDATED -> new NoSuchCamera();
            default -> new Unreachable("the camera failed with 0x" + Integer.toHexString(result) + " while " + step);
        };
    }

    static long pack(int high, int low) {
        return ((long) high << 32) | (low & 0xFFFF_FFFFL);
    }

    static int readHigh(long packed) {
        return (int) (packed >>> 32);
    }

    static int readLow(long packed) {
        return (int) packed;
    }

    static double readRate(long packed) {
        int denominator = readLow(packed);
        return denominator == 0 ? 0 : (double) Integer.toUnsignedLong(readHigh(packed)) / denominator;
    }

    private final class Reading implements CameraStream {

        private final MemorySegment source;
        private final MemorySegment reader;
        private final CameraDevice device;
        private final CameraMode mode;
        private final int stride;
        private final CameraFrames frames;
        private final Thread thread;
        private volatile boolean running = true;

        Reading(MemorySegment source, MemorySegment reader, CameraDevice device, CameraMode mode, int stride,
                CameraFrames frames) {
            this.source = source;
            this.reader = reader;
            this.device = device;
            this.mode = mode;
            this.stride = stride;
            this.frames = frames;
            this.thread = Thread.ofPlatform().daemon().name("jebol-camera").start(this::readFrames);
        }

        @Override
        public CameraDevice camera() {
            return device;
        }

        @Override
        public CameraMode mode() {
            return mode;
        }

        @Override
        public void stop() {
            if (!running) {
                return;
            }
            running = false;
            try {
                thread.join();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            com.release(reader);
            shutDown(source);
        }

        private void readFrames() {
            com.enterApartment();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment index = arena.allocate(ValueLayout.JAVA_INT);
                MemorySegment flags = arena.allocate(ValueLayout.JAVA_INT);
                MemorySegment time = arena.allocate(ValueLayout.JAVA_LONG);
                MemorySegment sample = arena.allocate(ValueLayout.ADDRESS);
                while (running) {
                    sample.set(ValueLayout.ADDRESS, 0, MemorySegment.NULL);
                    int result = com.invoke(reader, READ_SAMPLE, List.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
                            FIRST_VIDEO_STREAM, 0, index, flags, time, sample);
                    if (!running) {
                        com.release(sample.get(ValueLayout.ADDRESS, 0));
                        return;
                    }
                    if (result < 0 || (flags.get(ValueLayout.JAVA_INT, 0) & (READ_ERROR | END_OF_STREAM)) != 0) {
                        running = false;
                        frames.lost("the camera was lost");
                        return;
                    }
                    MemorySegment taken = sample.get(ValueLayout.ADDRESS, 0);
                    if (!taken.equals(MemorySegment.NULL)) {
                        try {
                            frames.arrived(copyFrame(taken));
                        } finally {
                            com.release(taken);
                        }
                    }
                }
            }
        }

        private CameraFrame copyFrame(MemorySegment sample) {
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment buffer = arena.allocate(ValueLayout.ADDRESS);
                WinRt.check(com.invoke(sample, CONVERT_TO_CONTIGUOUS_BUFFER, List.of(ValueLayout.ADDRESS), buffer),
                        "taking the frame's buffer");
                MemorySegment contiguous = buffer.get(ValueLayout.ADDRESS, 0);
                try {
                    MemorySegment bytes = arena.allocate(ValueLayout.ADDRESS);
                    MemorySegment length = arena.allocate(ValueLayout.JAVA_INT);
                    WinRt.check(com.invoke(contiguous, LOCK, List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                            ValueLayout.ADDRESS), bytes, MemorySegment.NULL, length), "locking the frame");
                    try {
                        byte[] pixels = bytes.get(ValueLayout.ADDRESS, 0)
                                .reinterpret(length.get(ValueLayout.JAVA_INT, 0))
                                .toArray(ValueLayout.JAVA_BYTE);
                        return FramePixels.fromBgra(pixels, mode.size().width(), mode.size().height(), stride);
                    } finally {
                        com.invoke(contiguous, UNLOCK, List.of());
                    }
                } finally {
                    com.release(contiguous);
                }
            }
        }
    }

    private CameraStream startReading(MemorySegment source, CameraDevice chosen, CameraRequest asked,
                                      CameraFrames frames) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment attributes = createAttributes(arena);
            MemorySegment reader = arena.allocate(ValueLayout.ADDRESS);
            try {
                WinRt.check(com.invoke(attributes, SET_UINT32, List.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT),
                        WinRt.guid(arena, ENABLE_VIDEO_PROCESSING), 1), "asking for video processing");
                check((int) call(function(readwrite, "MFCreateSourceReaderFromMediaSource", ValueLayout.ADDRESS,
                        ValueLayout.ADDRESS, ValueLayout.ADDRESS), source, attributes, reader), "making a reader");
            } finally {
                com.release(attributes);
            }
            MemorySegment opened = reader.get(ValueLayout.ADDRESS, 0);
            try {
                CameraMode mode = chooseNativeType(opened, asked);
                askForRgb32(opened, mode.size());
                return new Reading(source, opened, chosen, mode, readStride(opened, mode.size()), frames);
            } catch (RuntimeException failed) {
                com.release(opened);
                throw failed;
            }
        }
    }

    private CameraMode chooseNativeType(MemorySegment reader, CameraRequest asked) {
        List<CameraMode> modes = new ArrayList<>();
        List<Integer> nativeIndexOfMode = new ArrayList<>();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment type = arena.allocate(ValueLayout.ADDRESS);
            for (int at = 0; ; at++) {
                int result = com.invoke(reader, GET_NATIVE_MEDIA_TYPE,
                        List.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS),
                        FIRST_VIDEO_STREAM, at, type);
                if (result == NO_MORE_TYPES) {
                    break;
                }
                check(result, "listing the pictures it gives");
                MemorySegment native_ = type.get(ValueLayout.ADDRESS, 0);
                try {
                    Optional<Long> size = readUint64(native_, FRAME_SIZE);
                    if (size.isPresent()) {
                        modes.add(new CameraMode(new FrameSize(readHigh(size.get()), readLow(size.get())),
                                readUint64(native_, FRAME_RATE).map(MediaFoundationCamera::readRate).orElse(0.0)));
                        nativeIndexOfMode.add(at);
                    }
                } finally {
                    com.release(native_);
                }
            }
            if (modes.isEmpty()) {
                throw new Unreachable("the camera gives no picture this system can read");
            }
            CameraMode chosen = CameraMode.chooseNearest(modes, asked);
            check(com.invoke(reader, GET_NATIVE_MEDIA_TYPE,
                    List.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS),
                    FIRST_VIDEO_STREAM, nativeIndexOfMode.get(modes.indexOf(chosen)), type), "reading the chosen picture");
            MemorySegment native_ = type.get(ValueLayout.ADDRESS, 0);
            try {
                check(com.invoke(reader, SET_CURRENT_MEDIA_TYPE,
                        List.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
                        FIRST_VIDEO_STREAM, MemorySegment.NULL, native_), "choosing the picture");
            } finally {
                com.release(native_);
            }
            return chosen;
        }
    }

    private void askForRgb32(MemorySegment reader, FrameSize size) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment made = arena.allocate(ValueLayout.ADDRESS);
            WinRt.check((int) call(function(mfplat, "MFCreateMediaType", ValueLayout.ADDRESS), made),
                    "making a media type");
            MemorySegment type = made.get(ValueLayout.ADDRESS, 0);
            try {
                setGuid(type, MAJOR_TYPE, VIDEO);
                setGuid(type, SUBTYPE, RGB32);
                WinRt.check(com.invoke(type, SET_UINT64, List.of(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG),
                        WinRt.guid(arena, FRAME_SIZE), pack(size.width(), size.height())), "setting the frame size");
                check(com.invoke(reader, SET_CURRENT_MEDIA_TYPE,
                        List.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
                        FIRST_VIDEO_STREAM, MemorySegment.NULL, type), "asking for its picture as RGB32");
            } finally {
                com.release(type);
            }
        }
    }

    private int readStride(MemorySegment reader, FrameSize size) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment current = arena.allocate(ValueLayout.ADDRESS);
            check(com.invoke(reader, GET_CURRENT_MEDIA_TYPE, List.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS),
                    FIRST_VIDEO_STREAM, current), "reading the picture it gives");
            MemorySegment type = current.get(ValueLayout.ADDRESS, 0);
            try {
                MemorySegment stride = arena.allocate(ValueLayout.JAVA_INT);
                int result = com.invoke(type, GET_UINT32, List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS),
                        WinRt.guid(arena, DEFAULT_STRIDE), stride);
                return result < 0 ? size.width() * 4 : stride.get(ValueLayout.JAVA_INT, 0);
            } finally {
                com.release(type);
            }
        }
    }

    private Optional<Long> readUint64(MemorySegment attributes, UUID key) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment value = arena.allocate(ValueLayout.JAVA_LONG);
            int result = com.invoke(attributes, GET_UINT64, List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS),
                    WinRt.guid(arena, key), value);
            if (result == ATTRIBUTE_NOT_FOUND) {
                return Optional.empty();
            }
            check(result, "reading a picture's size or rate");
            return Optional.of(value.get(ValueLayout.JAVA_LONG, 0));
        }
    }

    private void setGuid(MemorySegment attributes, UUID key, UUID value) {
        try (Arena arena = Arena.ofConfined()) {
            WinRt.check(com.invoke(attributes, SET_GUID, List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS),
                    WinRt.guid(arena, key), WinRt.guid(arena, value)), "setting a media type's GUID");
        }
    }

    private MemorySegment activateSource(MemorySegment activate) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment source = arena.allocate(ValueLayout.ADDRESS);
            check(com.invoke(activate, ACTIVATE_OBJECT, List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS),
                    WinRt.guid(arena, MEDIA_SOURCE), source), "opening the camera");
            return source.get(ValueLayout.ADDRESS, 0);
        }
    }

    private void shutDown(MemorySegment source) {
        com.invoke(source, SHUTDOWN, List.of());
        com.release(source);
    }

    private Optional<String> readName(MemorySegment activate) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment text = arena.allocate(ValueLayout.ADDRESS);
            MemorySegment length = arena.allocate(ValueLayout.JAVA_INT);
            int result = com.invoke(activate, GET_ALLOCATED_STRING,
                    List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
                    WinRt.guid(arena, FRIENDLY_NAME), text, length);
            if (result < 0) {
                return Optional.empty();
            }
            MemorySegment characters = text.get(ValueLayout.ADDRESS, 0);
            try {
                return Optional.of(new String(characters.reinterpret(2L * length.get(ValueLayout.JAVA_INT, 0))
                        .toArray(ValueLayout.JAVA_CHAR)));
            } finally {
                freeTaskMemory(characters);
            }
        }
    }

    private <T> T enumerate(ActivatesUsed<T> use) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment attributes = createAttributes(arena);
            MemorySegment array = arena.allocate(ValueLayout.ADDRESS);
            MemorySegment count = arena.allocate(ValueLayout.JAVA_INT);
            try {
                setGuid(attributes, SOURCE_TYPE, SOURCE_TYPE_VIDEO_CAPTURE);
                WinRt.check((int) call(function(mf, "MFEnumDeviceSources", ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                        ValueLayout.ADDRESS), attributes, array, count), "listing the cameras");
            } finally {
                com.release(attributes);
            }
            int listed = count.get(ValueLayout.JAVA_INT, 0);
            MemorySegment activates = array.get(ValueLayout.ADDRESS, 0)
                    .reinterpret(ValueLayout.ADDRESS.byteSize() * listed);
            List<MemorySegment> each = new ArrayList<>();
            for (int at = 0; at < listed; at++) {
                each.add(activates.getAtIndex(ValueLayout.ADDRESS, at));
            }
            try {
                return use.use(each);
            } finally {
                each.forEach(com::release);
                freeTaskMemory(activates);
            }
        }
    }

    private MemorySegment createAttributes(Arena arena) {
        MemorySegment made = arena.allocate(ValueLayout.ADDRESS);
        WinRt.check((int) call(function(mfplat, "MFCreateAttributes", ValueLayout.ADDRESS, ValueLayout.JAVA_INT),
                made, 1), "making attributes");
        return made.get(ValueLayout.ADDRESS, 0);
    }

    private void freeTaskMemory(MemorySegment memory) {
        call(LINKER.downcallHandle(ole32.find("CoTaskMemFree").orElseThrow(),
                FunctionDescriptor.ofVoid(ValueLayout.ADDRESS)), memory);
    }

    private static void check(int result, String step) {
        if (result < 0) {
            throw translateFailure(result, isSwitchedOn(), step);
        }
    }

    private static void requireSwitchedOn() {
        if (!isSwitchedOn()) {
            throw new Unreachable(NO_CAMERA);
        }
        if (isDenied(WindowsRegistry.read(DESKTOP_APPS_CONSENT, "Value"))) {
            throw new RefusedByUser();
        }
    }

    private static boolean isSwitchedOn() {
        return !isDenied(WindowsRegistry.readMachine(CONSENT, "Value"))
                && !isDenied(WindowsRegistry.read(CONSENT, "Value"));
    }

    private static boolean isDenied(Optional<String> consent) {
        return consent.filter(DENY::equals).isPresent();
    }

    private static MethodHandle function(SymbolLookup library, String name, MemoryLayout... arguments) {
        return LINKER.downcallHandle(library.find(name).orElseThrow(),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, arguments));
    }

    private static Object call(MethodHandle handle, Object... arguments) {
        try {
            return handle.invokeWithArguments(arguments);
        } catch (Throwable unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }

    @FunctionalInterface
    private interface ActivatesUsed<T> {
        T use(List<MemorySegment> activates);
    }
}
