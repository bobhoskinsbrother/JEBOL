package org.jebol.domain.host;

public interface CameraFrames {

    void arrived(CameraFrame frame);

    void lost(String because);
}
