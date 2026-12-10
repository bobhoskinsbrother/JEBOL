package org.jebol.adapter.android;

import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Range;

import org.jebol.domain.host.CameraFrame;
import org.jebol.domain.host.CameraFrames;
import org.jebol.domain.host.CameraPort;
import org.jebol.domain.host.FramePixels;
import org.jebol.domain.host.FrameSize;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

final class Camera2Session {

    private static final int IMAGES_HELD = 3;
    private static final long SECONDS_TO_OPEN = 10;
    private static final String LOST = "the camera was lost";

    private final HandlerThread thread;
    private final ImageReader reader;
    private final CameraDevice device;
    private final CameraCaptureSession session;
    private final AtomicBoolean stopped;

    private Camera2Session(HandlerThread thread, ImageReader reader, CameraDevice device,
                           CameraCaptureSession session, AtomicBoolean stopped) {
        this.thread = thread;
        this.reader = reader;
        this.device = device;
        this.session = session;
        this.stopped = stopped;
    }

    static Camera2Session start(CameraManager manager, String cameraId, FrameSize size, Range<Integer> rates,
                                CameraFrames frames) {
        HandlerThread thread = new HandlerThread("jebol-camera");
        thread.start();
        Handler handler = new Handler(thread.getLooper());
        Executor onTheCameraThread = handler::post;
        AtomicBoolean stopped = new AtomicBoolean();
        ImageReader reader = ImageReader.newInstance(size.width(), size.height(), ImageFormat.YUV_420_888,
                IMAGES_HELD);
        reader.setOnImageAvailableListener(available -> {
            Image image = available.acquireLatestImage();
            if (image == null) {
                return;
            }
            try {
                if (!stopped.get()) {
                    frames.arrived(convertImage(image));
                }
            } finally {
                image.close();
            }
        }, handler);
        CompletableFuture<CameraDevice> opened = new CompletableFuture<>();
        try {
            manager.openCamera(cameraId, onTheCameraThread, new CameraDevice.StateCallback() {

                @Override
                public void onOpened(CameraDevice camera) {
                    opened.complete(camera);
                }

                @Override
                public void onDisconnected(CameraDevice camera) {
                    camera.close();
                    if (!opened.completeExceptionally(new CameraPort.InUse()) && !stopped.getAndSet(true)) {
                        frames.lost(LOST);
                    }
                }

                @Override
                public void onError(CameraDevice camera, int error) {
                    camera.close();
                    if (!opened.completeExceptionally(translateError(error)) && !stopped.getAndSet(true)) {
                        frames.lost(LOST);
                    }
                }
            });
            CameraDevice device = await(opened);
            CameraCaptureSession session = configure(device, reader, onTheCameraThread);
            CaptureRequest.Builder repeating = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            repeating.addTarget(reader.getSurface());
            repeating.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, rates);
            session.setRepeatingRequest(repeating.build(), null, handler);
            return new Camera2Session(thread, reader, device, session, stopped);
        } catch (CameraAccessException refused) {
            stopQuietly(thread, reader, opened);
            throw translateAccess(refused);
        } catch (SecurityException notAllowed) {
            stopQuietly(thread, reader, opened);
            throw new CameraPort.RefusedByUser();
        } catch (RuntimeException failed) {
            stopQuietly(thread, reader, opened);
            throw failed;
        }
    }

    void stop() {
        if (stopped.getAndSet(true)) {
            return;
        }
        session.close();
        device.close();
        reader.close();
        thread.quitSafely();
    }

    private static CameraCaptureSession configure(CameraDevice device, ImageReader reader, Executor executor)
            throws CameraAccessException {
        CompletableFuture<CameraCaptureSession> configured = new CompletableFuture<>();
        device.createCaptureSession(new SessionConfiguration(SessionConfiguration.SESSION_REGULAR,
                List.of(new OutputConfiguration(reader.getSurface())), executor,
                new CameraCaptureSession.StateCallback() {

                    @Override
                    public void onConfigured(CameraCaptureSession session) {
                        configured.complete(session);
                    }

                    @Override
                    public void onConfigureFailed(CameraCaptureSession session) {
                        configured.completeExceptionally(
                                new CameraPort.Unreachable("the camera could not give that size"));
                    }
                }));
        return await(configured);
    }

    private static <T> T await(CompletableFuture<T> answer) {
        try {
            return answer.get(SECONDS_TO_OPEN, TimeUnit.SECONDS);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof RuntimeException refused) {
                throw refused;
            }
            throw new CameraPort.Unreachable("the camera failed: " + failed.getCause());
        } catch (TimeoutException late) {
            throw new CameraPort.Unreachable("the camera did not open in " + SECONDS_TO_OPEN + " seconds");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new CameraPort.Unreachable("the camera's opening was interrupted");
        }
    }

    private static void stopQuietly(HandlerThread thread, ImageReader reader, CompletableFuture<CameraDevice> opened) {
        opened.thenAccept(CameraDevice::close);
        reader.close();
        thread.quitSafely();
    }

    private static RuntimeException translateError(int error) {
        return switch (error) {
            case CameraDevice.StateCallback.ERROR_CAMERA_IN_USE,
                 CameraDevice.StateCallback.ERROR_MAX_CAMERAS_IN_USE -> new CameraPort.InUse();
            case CameraDevice.StateCallback.ERROR_CAMERA_DISABLED ->
                    new CameraPort.Unreachable("the camera is disabled");
            default -> new CameraPort.Unreachable("the camera failed with error " + error);
        };
    }

    private static RuntimeException translateAccess(CameraAccessException refused) {
        return switch (refused.getReason()) {
            case CameraAccessException.CAMERA_IN_USE, CameraAccessException.MAX_CAMERAS_IN_USE ->
                    new CameraPort.InUse();
            case CameraAccessException.CAMERA_DISCONNECTED -> new CameraPort.NoSuchCamera();
            case CameraAccessException.CAMERA_DISABLED -> new CameraPort.Unreachable("the camera is disabled");
            default -> new CameraPort.Unreachable("the camera failed: " + refused.getMessage());
        };
    }

    private static CameraFrame convertImage(Image image) {
        Image.Plane[] planes = image.getPlanes();
        return FramePixels.fromYuvPlanes(copyPlane(planes[0]), planes[0].getRowStride(),
                copyPlane(planes[1]), copyPlane(planes[2]), planes[1].getRowStride(), planes[1].getPixelStride(),
                image.getWidth(), image.getHeight());
    }

    private static byte[] copyPlane(Image.Plane plane) {
        ByteBuffer buffer = plane.getBuffer();
        byte[] copied = new byte[buffer.remaining()];
        buffer.get(copied);
        return copied;
    }
}
