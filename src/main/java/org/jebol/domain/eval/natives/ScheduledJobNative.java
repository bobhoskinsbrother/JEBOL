package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.HostService;

public class ScheduledJobNative extends FiringNative {

    public ScheduledJobNative(GrantedServices granted) {
        super(granted, Firing.Kind.JOB, HostService.SCHEDULED_JOB);
    }

    @Override
    public String nativeName() {
        return "scheduled-job";
    }
}
