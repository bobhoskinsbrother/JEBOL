package org.jebol.adapter.host;

import java.io.IOException;
import java.io.OutputStream;

public final class APairedOnvifCamera {

    private APairedOnvifCamera() {
    }

    public static void main(String[] arguments) throws IOException {
        try (AnOnvifCamera onvif = AnOnvifCamera.onThisMachine()) {
            NetworkCameraPairing.unpair(AnOnvifCamera.DEVICE);
            NetworkCameraPairing.Outcome paired = NetworkCameraPairing.pair(AnOnvifCamera.DEVICE);
            if (!paired.isPaired()) {
                throw new IllegalStateException("not paired: status " + paired.status() + ", the camera heard "
                        + onvif.heard());
            }
            System.out.println("paired");
            System.out.flush();
            System.in.transferTo(OutputStream.nullOutputStream());
        } finally {
            NetworkCameraPairing.unpair(AnOnvifCamera.DEVICE);
            System.out.println("unpaired");
        }
    }
}
