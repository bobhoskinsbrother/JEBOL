package dev.jebol.application;

import dev.jebol.adapter.host.AddressNames;
import dev.jebol.domain.host.HostNames;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.ImagePort;
import dev.jebol.domain.host.MachinePort;
import dev.jebol.domain.host.ProcessPort;

import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

public interface PlatformUnderTest {

    HostPorts ports();

    MachinePort machine();

    ProcessPort processes();

    ImagePort images();

    HostNames hostNames();

    default AddressNames addressNames() {
        return AddressNames.checkedForward();
    }

    default int timeLimitFactor() {
        return 1;
    }

    static PlatformUnderTest current() {
        return TheOneFound.PLATFORM;
    }

    final class TheOneFound {

        private static final PlatformUnderTest PLATFORM = findExactlyOne();

        private TheOneFound() {
        }

        private static PlatformUnderTest findExactlyOne() {
            List<PlatformUnderTest> found = new ArrayList<>();
            ServiceLoader.load(PlatformUnderTest.class).forEach(found::add);
            if (found.size() != 1) {
                throw new IllegalStateException("a test run needs exactly one platform to build its interpreters on, "
                        + "named in META-INF/services/" + PlatformUnderTest.class.getName() + ", and found "
                        + found.size() + ": " + found);
            }
            return found.get(0);
        }
    }
}
