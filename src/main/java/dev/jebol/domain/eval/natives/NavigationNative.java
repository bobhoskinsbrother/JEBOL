package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.Navigation;
import dev.jebol.domain.host.ScreenPort;
import dev.jebol.domain.host.ServiceRefusal;
import dev.jebol.domain.value.ErrorCategory;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.StringValue;

import java.util.Locale;

public abstract class NavigationNative extends HostNative {

    private static final String NO_SERVICE = "no-service";
    private static final String NO_SCREEN = "this interpreter has no screen to keep a history on";

    protected NavigationNative(GrantedServices granted) {
        super(granted);
    }

    protected Navigation requireNavigation(Evaluator evaluator) {
        granted.require(HostService.NAVIGATION);
        ScreenPort screen = evaluator.ports().screen();
        if (!screen.hasDisplay()) {
            throw refuseAsNotPresent();
        }
        try {
            return screen.navigation();
        } catch (ScreenPort.Denied noHistory) {
            throw refuseAsNotPresent();
        }
    }

    private Raised refuseAsNotPresent() {
        String reason = NO_SCREEN + ", which is "
                + ServiceRefusal.NOT_PRESENT.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return new Raised(ErrorValue.of(ErrorCategory.ACCESS, NO_SERVICE, reason, StringValue.of(reason)));
    }
}
