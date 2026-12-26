package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.host.Firing;
import dev.jebol.domain.host.HostService;

public class ScheduledJobNative extends FiringNative {

    public ScheduledJobNative(GrantedServices granted) {
        super(granted, Firing.Kind.JOB, HostService.SCHEDULED_JOB);
    }

    @Override
    public String nativeName() {
        return "scheduled-job";
    }
}
