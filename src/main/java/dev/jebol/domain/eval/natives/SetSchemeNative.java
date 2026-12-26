package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.ports.CameraSchemeActor;
import dev.jebol.domain.eval.ports.LocationSchemeActor;
import dev.jebol.domain.eval.ports.NotificationSchemeActor;
import dev.jebol.domain.eval.ports.OptionalSchemeActor;
import dev.jebol.domain.eval.ports.OptionalSchemeActorsFound;
import dev.jebol.domain.eval.ports.SchemeActorNative;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class SetSchemeNative extends DefaultNative {

    private static final Set<String> SCHEMES_SERVED_NATIVELY = Set.of(
            "console", "tcp", "dns", "event", "checksum", "file", "dir", "crypt",
            "clipboard", "udp", "system", "callback", "bundled", "notification", "location", "camera");

    private static final int WHERE_STANDARD_SCHEME_KEEPS_ITS_NAME = 0;

    private static final int WHERE_STANDARD_SCHEME_KEEPS_ITS_ACTOR = 4;

    private final GrantedServices granted;

    public SetSchemeNative(GrantedServices granted) {
        this.granted = granted;
    }

    @Override
    public String nativeName() {
        return "set-scheme";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("scheme", Set.of(ObjectValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            List<ContextSlot> fields = ((ObjectValue) arguments.get(0)).context().slots();
            if (fields.size() <= WHERE_STANDARD_SCHEME_KEEPS_ITS_ACTOR
                    || !(fields.get(WHERE_STANDARD_SCHEME_KEEPS_ITS_NAME).value() instanceof WordValue named)) {
                return NoneValue.none();
            }
            Optional<OptionalSchemeActor> optional = OptionalSchemeActorsFound.findFor(named.canonical());
            if (optional.isEmpty() && !SCHEMES_SERVED_NATIVELY.contains(named.canonical())) {
                return NoneValue.none();
            }
            fields.get(WHERE_STANDARD_SCHEME_KEEPS_ITS_ACTOR).setBeneathAnyProtection(
                    optional.map(part -> part.make(granted)).orElseGet(() -> makeNativeActorFor(named)));
            return LogicValue.of(true);
        };
    }

    private Value makeNativeActorFor(AnyWordValue named) {
        if (named.canonical().equals("notification")) {
            return new NotificationSchemeActor(granted);
        }
        if (named.canonical().equals("location")) {
            return new LocationSchemeActor(granted);
        }
        if (named.canonical().equals("camera")) {
            return new CameraSchemeActor(granted);
        }
        return new SchemeActorNative(named.canonical());
    }
}
