package org.jebol.adapter.host;

import org.jebol.domain.host.CameraDevice;
import org.jebol.domain.host.CameraFacing;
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
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@SuppressWarnings("restricted")
public final class MacCamera implements CameraPort {

    private static final String AV_FOUNDATION = "/System/Library/Frameworks/AVFoundation.framework/AVFoundation";
    private static final String CORE_MEDIA = "/System/Library/Frameworks/CoreMedia.framework/CoreMedia";
    private static final String CORE_VIDEO = "/System/Library/Frameworks/CoreVideo.framework/CoreVideo";
    private static final String DISPATCH = "/usr/lib/system/libdispatch.dylib";
    private static final List<String> DEVICE_TYPES = List.of("AVCaptureDeviceTypeBuiltInWideAngleCamera",
            "AVCaptureDeviceTypeExternal", "AVCaptureDeviceTypeContinuityCamera");
    private static final long BGRA = 0x42475241L;
    private static final long READ_ONLY = 1L;
    private static final long POSITION_BACK = 1;
    private static final long POSITION_FRONT = 2;
    private static final long NOT_DETERMINED = 0;
    private static final long AUTHORISED = 3;
    private static final Duration TO_ANSWER_THE_USER = Duration.ofMinutes(5);
    private static final String FRAME_METHOD_TYPES = "v@:@^{opaqueCMSampleBuffer=}@";
    private static final Map<Long, CameraFrames> STREAMING = new ConcurrentHashMap<>();
    private static final Map<Long, CameraFrames> WATCHED_DEVICES = new ConcurrentHashMap<>();

    private final Optional<String> unreachable;
    private final ObjC objC;
    private final MethodHandle imageBuffer;
    private final MethodHandle lockBase;
    private final MethodHandle unlockBase;
    private final MethodHandle baseAddress;
    private final MethodHandle bytesPerRow;
    private final MethodHandle width;
    private final MethodHandle height;
    private final MethodHandle dimensions;
    private final MemorySegment mediaTypeVideo;
    private final MemorySegment pixelFormatKey;
    private final MemorySegment disconnected;
    private final SymbolLookup avFoundation;
    private MemorySegment delegate = MemorySegment.NULL;
    private MemorySegment queue = MemorySegment.NULL;
    private MemorySegment accessAnswered = MemorySegment.NULL;
    private volatile CompletableFuture<Boolean> accessAnswer = new CompletableFuture<>();

    private MacCamera(Optional<String> unreachable) {
        this.unreachable = unreachable;
        this.objC = new ObjC(List.of("Foundation", "AVFoundation", "CoreMedia", "CoreVideo"));
        Linker linker = Linker.nativeLinker();
        avFoundation = SymbolLookup.libraryLookup(AV_FOUNDATION, Arena.global());
        SymbolLookup coreMedia = SymbolLookup.libraryLookup(CORE_MEDIA, Arena.global());
        SymbolLookup coreVideo = SymbolLookup.libraryLookup(CORE_VIDEO, Arena.global());
        imageBuffer = linker.downcallHandle(coreMedia.find("CMSampleBufferGetImageBuffer").orElseThrow(),
                FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        dimensions = linker.downcallHandle(coreMedia.find("CMVideoFormatDescriptionGetDimensions").orElseThrow(),
                FunctionDescriptor.of(MemoryLayout.structLayout(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT),
                        ValueLayout.ADDRESS));
        lockBase = linker.downcallHandle(coreVideo.find("CVPixelBufferLockBaseAddress").orElseThrow(),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG));
        unlockBase = linker.downcallHandle(coreVideo.find("CVPixelBufferUnlockBaseAddress").orElseThrow(),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG));
        baseAddress = linker.downcallHandle(coreVideo.find("CVPixelBufferGetBaseAddress").orElseThrow(),
                FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        bytesPerRow = readSize(linker, coreVideo, "CVPixelBufferGetBytesPerRow");
        width = readSize(linker, coreVideo, "CVPixelBufferGetWidth");
        height = readSize(linker, coreVideo, "CVPixelBufferGetHeight");
        mediaTypeVideo = readConstant(avFoundation, "AVMediaTypeVideo");
        disconnected = readConstant(avFoundation, "AVCaptureDeviceWasDisconnectedNotification");
        pixelFormatKey = readConstant(coreVideo, "kCVPixelBufferPixelFormatTypeKey");
    }

    public static CameraPort startedFor(String identity) {
        MacCamera camera = new MacCamera(Optional.empty());
        String bundle = camera.objC.read(camera.objC.send(camera.objC.send(camera.objC.type("NSBundle"),
                "mainBundle"), "bundleIdentifier"));
        if (!bundle.equals(identity)) {
            return new MacCamera(Optional.of("a packaged app is needed: this process is "
                    + (bundle.isEmpty() ? "in no app bundle" : "the bundle " + bundle) + ", not " + identity));
        }
        camera.makeDelegate();
        return camera;
    }

    @Override
    public List<CameraDevice> cameras() {
        List<MemorySegment> devices = listDevices();
        List<CameraDevice> cameras = new ArrayList<>();
        for (int at = 0; at < devices.size(); at++) {
            cameras.add(new CameraDevice(at + 1, objC.read(objC.send(devices.get(at), "localizedName")),
                    readFacing(devices.get(at))));
        }
        return cameras;
    }

    @Override
    public CameraStream open(CameraRequest asked, CameraFrames frames) {
        unreachable.ifPresent(why -> {
            throw new Unreachable(why);
        });
        requireAllowed();
        List<MemorySegment> devices = listDevices();
        if (devices.isEmpty()) {
            throw new Unreachable(NO_CAMERA);
        }
        CameraDevice chosen = asked.choose(cameras()).orElseThrow(NoSuchCamera::new);
        MemorySegment device = devices.get(chosen.id() - 1);
        List<MemorySegment> formats = listItems(objC.send(device, "formats"));
        List<CameraMode> modes = new ArrayList<>();
        List<MemorySegment> formatOfMode = new ArrayList<>();
        for (MemorySegment format : formats) {
            FrameSize size = readDimensions(objC.send(format, "formatDescription"));
            for (MemorySegment range : listItems(objC.send(format, "videoSupportedFrameRateRanges"))) {
                modes.add(new CameraMode(size, objC.sendForDecimal(range, "maxFrameRate")));
                formatOfMode.add(format);
            }
        }
        if (modes.isEmpty()) {
            throw new Unreachable("the camera gives no picture this system can read");
        }
        CameraMode mode = CameraMode.chooseNearest(modes, asked);
        return startSession(device, formatOfMode.get(modes.indexOf(mode)), chosen, mode, frames);
    }

    private CameraStream startSession(MemorySegment device, MemorySegment format, CameraDevice chosen,
                                      CameraMode mode, CameraFrames frames) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment error = arena.allocate(ValueLayout.ADDRESS);
            MemorySegment input = objC.send(objC.type("AVCaptureDeviceInput"), "deviceInputWithDevice:error:",
                    device, error);
            if (input.equals(MemorySegment.NULL)) {
                throw new InUse();
            }
            MemorySegment session = objC.send(objC.send(objC.type("AVCaptureSession"), "alloc"), "init");
            objC.send(session, "beginConfiguration");
            if (!objC.sendForBoolean(session, "canAddInput:", input)) {
                throw new InUse();
            }
            objC.send(session, "addInput:", input);
            if (objC.sendForBoolean(device, "lockForConfiguration:", MemorySegment.NULL)) {
                objC.send(device, "setActiveFormat:", format);
                objC.send(device, "unlockForConfiguration");
            }
            MemorySegment output = objC.send(objC.send(objC.type("AVCaptureVideoDataOutput"), "alloc"), "init");
            objC.send(output, "setVideoSettings:", objC.send(objC.type("NSDictionary"), "dictionaryWithObject:forKey:",
                    objC.send(objC.type("NSNumber"), "numberWithLong:", BGRA), pixelFormatKey));
            objC.send(output, "setAlwaysDiscardsLateVideoFrames:", true);
            objC.send(output, "setSampleBufferDelegate:queue:", delegate, queue);
            objC.send(session, "addOutput:", output);
            objC.send(session, "commitConfiguration");
            STREAMING.put(output.address(), frames);
            WATCHED_DEVICES.put(device.address(), frames);
            objC.send(objC.send(objC.type("NSNotificationCenter"), "defaultCenter"),
                    "addObserver:selector:name:object:", delegate, objC.selector("deviceGone:"), disconnected, device);
            objC.send(session, "startRunning");
            return new MacStream(session, output, device, chosen, mode);
        }
    }

    private final class MacStream implements CameraStream {

        private final MemorySegment session;
        private final MemorySegment output;
        private final MemorySegment device;
        private final CameraDevice chosen;
        private final CameraMode mode;
        private boolean stopped;

        MacStream(MemorySegment session, MemorySegment output, MemorySegment device, CameraDevice chosen,
                  CameraMode mode) {
            this.session = session;
            this.output = output;
            this.device = device;
            this.chosen = chosen;
            this.mode = mode;
        }

        @Override
        public CameraDevice camera() {
            return chosen;
        }

        @Override
        public CameraMode mode() {
            return mode;
        }

        @Override
        public void stop() {
            if (stopped) {
                return;
            }
            stopped = true;
            STREAMING.remove(output.address());
            WATCHED_DEVICES.remove(device.address());
            objC.send(objC.send(objC.type("NSNotificationCenter"), "defaultCenter"),
                    "removeObserver:name:object:", delegate, disconnected, device);
            objC.send(session, "stopRunning");
            objC.send(session, "release");
            objC.send(output, "release");
        }
    }

    private void makeDelegate() {
        MemorySegment dispatch = SymbolLookup.libraryLookup(DISPATCH, Arena.global())
                .find("dispatch_queue_create").orElseThrow();
        queue = (MemorySegment) invoke(Linker.nativeLinker().downcallHandle(dispatch,
                FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS)),
                Arena.global().allocateFrom("org.jebol.camera"), MemorySegment.NULL);
        accessAnswered = objC.block(ObjC.upcall(bind("answerAccess", MemorySegment.class, boolean.class),
                FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.JAVA_BOOLEAN)));
        delegate = objC.makeClass("JebolCameraDelegate", "AVCaptureVideoDataOutputSampleBufferDelegate", List.of(
                new ObjC.Method("captureOutput:didOutputSampleBuffer:fromConnection:",
                        ObjC.upcall(bind("takeFrame", MemorySegment.class, MemorySegment.class, MemorySegment.class,
                                MemorySegment.class, MemorySegment.class),
                                FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                                        ValueLayout.ADDRESS, ValueLayout.ADDRESS)), FRAME_METHOD_TYPES),
                new ObjC.Method("deviceGone:", ObjC.upcall(bind("loseDevice", MemorySegment.class,
                        MemorySegment.class, MemorySegment.class),
                        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS)),
                        "v@:@")));
    }

    private void takeFrame(MemorySegment self, MemorySegment command, MemorySegment output, MemorySegment sample,
                           MemorySegment connection) {
        CameraFrames frames = STREAMING.get(output.address());
        if (frames == null) {
            return;
        }
        MemorySegment pixels = (MemorySegment) invoke(imageBuffer, sample);
        if (pixels.equals(MemorySegment.NULL)) {
            return;
        }
        invoke(lockBase, pixels, READ_ONLY);
        try {
            int wide = (int) (long) invoke(width, pixels);
            int high = (int) (long) invoke(height, pixels);
            int row = (int) (long) invoke(bytesPerRow, pixels);
            byte[] bytes = ((MemorySegment) invoke(baseAddress, pixels)).reinterpret((long) row * high)
                    .toArray(ValueLayout.JAVA_BYTE);
            frames.arrived(FramePixels.fromBgra(bytes, wide, high, row));
        } finally {
            invoke(unlockBase, pixels, READ_ONLY);
        }
    }

    private void loseDevice(MemorySegment self, MemorySegment command, MemorySegment notification) {
        CameraFrames frames = WATCHED_DEVICES.remove(objC.send(notification, "object").address());
        if (frames != null) {
            frames.lost("the camera was unplugged");
        }
    }

    private void answerAccess(MemorySegment block, boolean granted) {
        accessAnswer.complete(granted);
    }

    private void requireAllowed() {
        long status = objC.sendForNumber(objC.type("AVCaptureDevice"), "authorizationStatusForMediaType:",
                mediaTypeVideo);
        if (status == AUTHORISED) {
            return;
        }
        if (status != NOT_DETERMINED) {
            throw new RefusedByUser();
        }
        accessAnswer = new CompletableFuture<>();
        objC.send(objC.type("AVCaptureDevice"), "requestAccessForMediaType:completionHandler:", mediaTypeVideo,
                accessAnswered);
        try {
            if (!accessAnswer.get(TO_ANSWER_THE_USER.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new RefusedByUser();
            }
        } catch (TimeoutException unanswered) {
            throw new RefusedByUser();
        } catch (ExecutionException failed) {
            throw new Unreachable("asking for the camera failed: " + failed.getCause());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new RefusedByUser();
        }
    }

    private List<MemorySegment> listDevices() {
        List<MemorySegment> types = new ArrayList<>();
        for (String name : DEVICE_TYPES) {
            avFoundation.find(name).ifPresent(symbol ->
                    types.add(symbol.reinterpret(ValueLayout.ADDRESS.byteSize()).get(ValueLayout.ADDRESS, 0)));
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment listed = arena.allocate(ValueLayout.ADDRESS, types.size());
            for (int at = 0; at < types.size(); at++) {
                listed.setAtIndex(ValueLayout.ADDRESS, at, types.get(at));
            }
            MemorySegment array = objC.send(objC.type("NSArray"), "arrayWithObjects:count:", listed,
                    (long) types.size());
            MemorySegment discovery = objC.send(objC.type("AVCaptureDeviceDiscoverySession"),
                    "discoverySessionWithDeviceTypes:mediaType:position:", array, mediaTypeVideo, 0L);
            return listItems(objC.send(discovery, "devices"));
        }
    }

    private List<MemorySegment> listItems(MemorySegment array) {
        long count = objC.sendForNumber(array, "count");
        List<MemorySegment> items = new ArrayList<>();
        for (long at = 0; at < count; at++) {
            items.add(objC.send(array, "objectAtIndex:", at));
        }
        return items;
    }

    private CameraFacing readFacing(MemorySegment device) {
        long position = objC.sendForNumber(device, "position");
        if (position == POSITION_FRONT) {
            return CameraFacing.FRONT;
        }
        return position == POSITION_BACK ? CameraFacing.BACK : CameraFacing.EXTERNAL;
    }

    private FrameSize readDimensions(MemorySegment description) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment pair = (MemorySegment) invoke(dimensions.bindTo(arena), description);
            return new FrameSize(pair.get(ValueLayout.JAVA_INT, 0), pair.get(ValueLayout.JAVA_INT, Integer.BYTES));
        }
    }

    private static MemorySegment readConstant(SymbolLookup library, String name) {
        return library.find(name).orElseThrow().reinterpret(ValueLayout.ADDRESS.byteSize())
                .get(ValueLayout.ADDRESS, 0);
    }

    private static MethodHandle readSize(Linker linker, SymbolLookup library, String name) {
        return linker.downcallHandle(library.find(name).orElseThrow(),
                FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
    }

    private MethodHandle bind(String name, Class<?>... parameters) {
        try {
            return MethodHandles.lookup().findVirtual(MacCamera.class, name,
                    MethodType.methodType(void.class, parameters)).bindTo(this);
        } catch (ReflectiveOperationException missing) {
            throw new IllegalStateException(missing);
        }
    }

    private static Object invoke(MethodHandle handle, Object... arguments) {
        try {
            return handle.invokeWithArguments(arguments);
        } catch (Throwable unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }
}
