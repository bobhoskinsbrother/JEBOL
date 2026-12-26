package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.host.Firing;
import dev.jebol.domain.host.HostService;

public class AlarmNative extends FiringNative {

    public AlarmNative(GrantedServices granted) {
        super(granted, Firing.Kind.ALARM, HostService.ALARM);
    }

    @Override
    public String nativeName() {
        return "alarm";
    }
}
