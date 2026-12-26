package dev.jebol.android;

import dev.jebol.adapter.android.AndroidHost;
import dev.jebol.adapter.android.AndroidHostNames;
import dev.jebol.adapter.android.AndroidImage;
import dev.jebol.adapter.android.AndroidMachine;
import dev.jebol.application.PlatformUnderTest;
import dev.jebol.domain.host.HostNames;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.ImagePort;
import dev.jebol.domain.host.MachinePort;
import dev.jebol.domain.host.ProcessPort;

public final class TheAndroidPlatform implements PlatformUnderTest {

    private static final int EMULATED_SLOWNESS = 10;

    @Override
    public HostPorts ports() {
        return new AndroidHost().ports();
    }

    @Override
    public MachinePort machine() {
        return new AndroidMachine();
    }

    @Override
    public ProcessPort processes() {
        return ProcessPort.none();
    }

    @Override
    public ImagePort images() {
        return new AndroidImage();
    }

    @Override
    public HostNames hostNames() {
        return new AndroidHostNames();
    }

    @Override
    public int timeLimitFactor() {
        return EMULATED_SLOWNESS;
    }

    @Override
    public String toString() {
        return "Android";
    }
}
