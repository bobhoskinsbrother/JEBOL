package org.jebol.adapter.android;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.util.Range;
import android.util.Size;

import org.jebol.domain.host.CameraDevice;
import org.jebol.domain.host.CameraFacing;
import org.jebol.domain.host.CameraFrames;
import org.jebol.domain.host.CameraMode;
import org.jebol.domain.host.CameraPort;
import org.jebol.domain.host.CameraRequest;
import org.jebol.domain.host.CameraStream;
import org.jebol.domain.host.FrameSize;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class AndroidCamera implements CameraPort {

    private static final String CAMERA = Manifest.permission.CAMERA;

    private final Context context;
    private final Optional<ActivityRequests> requests;
    private final Set<String> openHere = new HashSet<>();

    public AndroidCamera(Context context, Optional<ActivityRequests> requests) {
        this.context = context;
        this.requests = requests;
    }

    @Override
    public List<CameraDevice> cameras() {
        CameraManager manager = context.getSystemService(CameraManager.class);
        if (manager == null) {
            return List.of();
        }
        List<String> ids = listIds(manager);
        List<CameraDevice> cameras = new ArrayList<>();
        for (int at = 0; at < ids.size(); at++) {
            CameraFacing facing = readFacing(manager, ids.get(at));
            cameras.add(new CameraDevice(at + 1, facing.word() + " camera " + ids.get(at), facing));
        }
        return cameras;
    }

    @Override
    public CameraStream open(CameraRequest asked, CameraFrames frames) {
        requireAllowed();
        CameraManager manager = context.getSystemService(CameraManager.class);
        List<CameraDevice> cameras = cameras();
        if (manager == null || cameras.isEmpty()) {
            throw new Unreachable(NO_CAMERA);
        }
        CameraDevice chosen = asked.choose(cameras).orElseThrow(NoSuchCamera::new);
        String cameraId = listIds(manager).get(chosen.id() - 1);
        synchronized (openHere) {
            if (!openHere.add(cameraId)) {
                throw new InUse();
            }
        }
        try {
            CameraCharacteristics characteristics = manager.getCameraCharacteristics(cameraId);
            List<Range<Integer>> rates = Arrays.asList(
                    characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES));
            CameraMode mode = CameraMode.chooseNearest(listModes(characteristics, rates), asked);
            Camera2Session session = Camera2Session.start(manager, cameraId, mode.size(),
                    chooseRange(rates, (int) mode.rate()), frames);
            return new AndroidStream(cameraId, chosen, mode, session);
        } catch (CameraAccessException | RuntimeException failed) {
            release(cameraId);
            if (failed instanceof RuntimeException thrown) {
                throw thrown;
            }
            throw new Unreachable("the camera failed: " + failed.getMessage());
        }
    }

    private final class AndroidStream implements CameraStream {

        private final String cameraId;
        private final CameraDevice device;
        private final CameraMode mode;
        private final Camera2Session session;

        AndroidStream(String cameraId, CameraDevice device, CameraMode mode, Camera2Session session) {
            this.cameraId = cameraId;
            this.device = device;
            this.mode = mode;
            this.session = session;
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
            session.stop();
            release(cameraId);
        }
    }

    private void release(String cameraId) {
        synchronized (openHere) {
            openHere.remove(cameraId);
        }
    }

    private static List<String> listIds(CameraManager manager) {
        try {
            return List.of(manager.getCameraIdList());
        } catch (CameraAccessException unreadable) {
            return List.of();
        }
    }

    private static CameraFacing readFacing(CameraManager manager, String cameraId) {
        try {
            Integer facing = manager.getCameraCharacteristics(cameraId).get(CameraCharacteristics.LENS_FACING);
            if (facing == null) {
                return CameraFacing.EXTERNAL;
            }
            return switch (facing) {
                case CameraCharacteristics.LENS_FACING_FRONT -> CameraFacing.FRONT;
                case CameraCharacteristics.LENS_FACING_BACK -> CameraFacing.BACK;
                default -> CameraFacing.EXTERNAL;
            };
        } catch (CameraAccessException unreadable) {
            return CameraFacing.EXTERNAL;
        }
    }

    private static List<CameraMode> listModes(CameraCharacteristics characteristics, List<Range<Integer>> rates) {
        StreamConfigurationMap streams = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        if (streams == null) {
            throw new Unreachable("the camera lists no picture sizes");
        }
        List<CameraMode> modes = new ArrayList<>();
        for (Size size : streams.getOutputSizes(ImageFormat.YUV_420_888)) {
            rates.stream().map(range -> range.getUpper().intValue()).distinct().forEach(rate ->
                    modes.add(new CameraMode(new FrameSize(size.getWidth(), size.getHeight()), rate)));
        }
        return modes;
    }

    private static Range<Integer> chooseRange(List<Range<Integer>> rates, int rate) {
        return rates.stream()
                .filter(range -> range.getUpper().intValue() == rate)
                .max(Comparator.comparingInt(range -> range.getLower().intValue()))
                .orElseThrow(() -> new Unreachable("the camera has no rate of " + rate));
    }

    private void requireAllowed() {
        if (!isDeclared()) {
            throw new Unreachable("the app does not list camera under uses in its app.reb");
        }
        if (isGranted()) {
            return;
        }
        if (requests.isEmpty()) {
            throw new Unreachable("no screen of the app's is open to ask the user to allow the camera");
        }
        requests.get().requestPermission(CAMERA);
        if (!isGranted()) {
            throw new RefusedByUser();
        }
    }

    private boolean isGranted() {
        return context.checkSelfPermission(CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isDeclared() {
        try {
            String[] requested = context.getPackageManager().getPackageInfo(context.getPackageName(),
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS)).requestedPermissions;
            return requested != null && Arrays.asList(requested).contains(CAMERA);
        } catch (PackageManager.NameNotFoundException unknown) {
            return false;
        }
    }
}
