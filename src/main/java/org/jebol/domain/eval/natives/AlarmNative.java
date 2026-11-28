package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.HostService;

public class AlarmNative extends FiringNative {

    public AlarmNative(GrantedServices granted) {
        super(granted, Firing.Kind.ALARM, HostService.ALARM);
    }

    @Override
    public String nativeName() {
        return "alarm";
    }
}
