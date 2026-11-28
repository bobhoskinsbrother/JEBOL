package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.Scheduled;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.ErrorCategory;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.FileValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

public abstract class BackgroundNative extends HostNative {

    private static final String NO_SERVICE = "no-service";
    private static final String INEXACT = "inexact";

    protected BackgroundNative(GrantedServices granted) {
        super(granted);
    }

    protected <T> T askBackground(Evaluator evaluator, HostService service, Function<BackgroundPort, T> asking) {
        granted.require(service);
        try {
            return asking.apply(evaluator.ports().background());
        } catch (BackgroundPort.Unreachable unreachable) {
            String reason = unreachable.getMessage() + ", which is not present";
            throw new Raised(ErrorValue.of(ErrorCategory.ACCESS, NO_SERVICE, reason, StringValue.of(reason)));
        }
    }

    protected HostService grantedSchedulingService() {
        return granted.allow(HostService.SCHEDULED_JOB) ? HostService.SCHEDULED_JOB : HostService.ALARM;
    }

    protected static Value describe(Scheduled scheduled) {
        List<Value> described = new ArrayList<>(List.of(
                WordValue.of(scheduled.firing().name()),
                TimingDialect.write(scheduled.firing().timing()),
                FileValue.of(scheduled.firing().script())));
        if (!scheduled.isExact()) {
            described.add(WordValue.of(INEXACT));
        }
        return BlockValue.of(described);
    }
}
