package dev.jebol.adapter.host;

import dev.jebol.application.PlatformUnderTest;
import dev.jebol.domain.host.HostNames;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.ImagePort;
import dev.jebol.domain.host.MachinePort;
import dev.jebol.domain.host.ProcessPort;

public final class TheJvmDesktop implements PlatformUnderTest {

    @Override
    public HostPorts ports() {
        return new JavaHost().ports();
    }

    @Override
    public MachinePort machine() {
        return new JavaMachine();
    }

    @Override
    public ProcessPort processes() {
        return new JavaProcess();
    }

    @Override
    public ImagePort images() {
        return new JavaImage();
    }

    @Override
    public HostNames hostNames() {
        return Uts46::toAsciiHostName;
    }

    @Override
    public AddressNames addressNames() {
        return ResolverAddressNames.builtIn();
    }

    @Override
    public String toString() {
        return "the JVM's desktop";
    }
}
