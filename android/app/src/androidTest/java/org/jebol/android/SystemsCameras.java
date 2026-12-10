package org.jebol.android;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraManager;
import android.util.Size;

import org.jebol.domain.host.CameraFacing;
import org.jebol.domain.host.FrameSize;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public final class SystemsCameras {

    private SystemsCameras() {
    }

    public static List<CameraFacing> facingsInOrder(Context context) throws CameraAccessException {
        CameraManager manager = context.getSystemService(CameraManager.class);
        List<CameraFacing> facings = new ArrayList<>();
        for (String id : manager.getCameraIdList()) {
            Integer lens = manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
            facings.add(lens == null ? CameraFacing.EXTERNAL : switch (lens) {
                case CameraCharacteristics.LENS_FACING_BACK -> CameraFacing.BACK;
                case CameraCharacteristics.LENS_FACING_FRONT -> CameraFacing.FRONT;
                default -> CameraFacing.EXTERNAL;
            });
        }
        return facings;
    }

    public static FrameSize sizeNearest(Context context, Optional<CameraFacing> facing, FrameSize wanted)
            throws CameraAccessException {
        CameraManager manager = context.getSystemService(CameraManager.class);
        List<CameraFacing> facings = facingsInOrder(context);
        int chosen = facing.map(facings::indexOf).orElse(0);
        CameraCharacteristics characteristics = manager.getCameraCharacteristics(manager.getCameraIdList()[chosen]);
        Size[] sizes = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                .getOutputSizes(ImageFormat.YUV_420_888);
        long wantedArea = (long) wanted.width() * wanted.height();
        Size nearest = Arrays.stream(sizes)
                .min(Comparator.<Size>comparingLong(size -> Math.abs((long) size.getWidth() * size.getHeight() - wantedArea))
                        .thenComparingInt(size -> Math.abs(size.getWidth() - wanted.width())))
                .orElseThrow();
        return new FrameSize(nearest.getWidth(), nearest.getHeight());
    }

    public static String idsAsWords(Context context) throws CameraAccessException {
        return IntStream.rangeClosed(1, facingsInOrder(context).size())
                .mapToObj(String::valueOf)
                .collect(Collectors.joining(" ", "[", "]"));
    }

    public static String facingsAsWords(Context context) throws CameraAccessException {
        return facingsInOrder(context).stream()
                .map(facing -> facing.name().toLowerCase(Locale.ROOT))
                .collect(Collectors.joining(" ", "[", "]"));
    }
}
