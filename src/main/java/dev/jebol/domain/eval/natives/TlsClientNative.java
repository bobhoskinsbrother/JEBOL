package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.CertificateAuthority;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.NetworkPort;
import dev.jebol.domain.host.SecureSession;
import dev.jebol.domain.host.ServerCheck;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.ErrorCategory;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.TupleValue;
import dev.jebol.domain.value.Value;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public class TlsClientNative extends HostNative {

    public TlsClientNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "tls-client";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("host", Set.of(StringValue.TYPE, TupleValue.TYPE)),
                Parameter.of("port", Set.of(IntegerValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.CERTIFICATES);
            String host = readAsciiHost(arguments.get(0), evaluator);
            int port = (int) ((IntegerValue) arguments.get(1)).magnitude();
            CertificateAuthority authority = evaluator.ports().certificateAuthority();
            ServerCheck check = chain -> authority.findMistrust(host, chain);
            try {
                SecureSession session = evaluator.ports().secureTransport().startClient(host, port, check);
                return TlsSessions.wrap(session, host, evaluator);
            } catch (NetworkPort.Refused refused) {
                throw new Raised(ErrorValue.of(ErrorCategory.ACCESS, refused.errorId(), refused.getMessage(),
                        StringValue.of(refused.subject())));
            }
        };
    }

    private String readAsciiHost(Value host, Evaluator evaluator) {
        if (host instanceof TupleValue address) {
            return Arrays.stream(address.segments()).mapToObj(String::valueOf).collect(Collectors.joining("."));
        }
        String written = ((AnyStringValue) host).text();
        Optional<String> ascii = evaluator.ports().network().asciiHostName(written);
        return ascii.orElseThrow(() -> new Raised(ErrorValue.of(ErrorCategory.ACCESS, "no-connect",
                "UTS #46 refuses the host name " + written, StringValue.of(written))));
    }
}
