package dev.jebol.ios;

import dev.jebol.domain.host.CameraFrames;

import java.util.HashMap;
import java.util.Map;

final class CameraHub {

    private final Map<Integer, CameraFrames> filming = new HashMap<>();
    private int lastStream;

    int startStream(CameraFrames frames) {
        lastStream = lastStream == Integer.MAX_VALUE ? 1 : lastStream + 1;
        filming.put(lastStream, frames);
        return lastStream;
    }

    boolean stopStream(int stream) {
        return filming.remove(stream) != null;
    }

    void stopEveryStream() {
        filming.clear();
    }

    void hearFrames() {
        NativeBridge.takeFrame().ifPresent(filmed -> {
            CameraFrames frames = filming.get(filmed.stream());
            if (frames != null) {
                frames.arrived(filmed.frame());
            }
        });
    }

    void lost(String heard) {
        String[] fields = heard.split(" ", 2);
        try {
            CameraFrames frames = filming.remove(Integer.parseInt(fields[0]));
            if (frames != null) {
                frames.lost(fields.length > 1 ? fields[1] : "");
            }
        } catch (NumberFormatException notAStream) {
            return;
        }
    }
}
