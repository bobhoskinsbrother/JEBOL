package org.jebol.domain.host;

public interface CameraStream {

    CameraDevice camera();

    CameraMode mode();

    void stop();
}
