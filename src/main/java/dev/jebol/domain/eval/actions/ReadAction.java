package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.ports.ActionSentToPort;
import dev.jebol.domain.eval.ports.PortRequest;
import dev.jebol.domain.eval.ports.Ports;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.SourceOrigin;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.WordValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.TypesetValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class ReadAction extends PortAction {

    private static final String BUNDLED = "bundled";

    public ReadAction(GrantedServices granted, Ports ports) {
        super(granted, ports);
    }

    @Override
    public String nativeName() {
        return "read";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("source",
                        Set.of(FileValue.TYPE, PortValue.TYPE, UrlValue.TYPE, BlockValue.TYPE, WordValue.TYPE)),
                Parameter.belongTo("part", "length", TypesetValue.NUMBER.members()),
                Parameter.belongTo("seek", "index", TypesetValue.NUMBER.members()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("part", "seek", "string", "binary", "lines", "all");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            PortRequest asked = readRequest(arguments, refinements);
            Value source = arguments.get(0);
            if (source instanceof PortValue port) {
                return port.isAFile()
                        ? ports.readFromFileBehind(port, evaluator, asked)
                        : ports.readFrom(port, evaluator, arguments, asked);
            }
            Optional<String> behindUrl = ports.findFileNamedByUrl(source, evaluator, context);
            if (behindUrl.isEmpty() && ports.routesToScheme(source)) {
                PortValue routed = ports.openPortFor(source, evaluator, context);
                Value fetched = ActionSentToPort
                        .answerOnPort(routed, this, arguments, refinements, evaluator)
                        .orElseGet(() -> ports.readFrom(routed, evaluator, arguments, asked));
                return source instanceof UrlValue url && evaluator.isWatched() && !routed.schemeName().equals(BUNDLED)
                        ? tellOrigin(fetched, url.text(), refinements)
                        : fetched;
            }
            AnyStringValue file = behindUrl.<AnyStringValue>map(FileValue::of)
                    .orElseGet(() -> (AnyStringValue) source);
            Value read = ports.readFile(file, evaluator, asked);
            return evaluator.isWatched()
                    ? tellOrigin(read, evaluator.ports().files().sourceAddressFor(file.text()), refinements)
                    : read;
        };
    }

    private Value tellOrigin(Value read, String file, Set<String> refinements) {
        if (!refinements.contains("seek")) {
            SourceOrigin origin = new SourceOrigin(file, 1);
            if (read instanceof BinaryValue octets) {
                octets.storage().comesFrom(origin);
            } else if (read instanceof StringValue text) {
                text.storage().comesFrom(origin);
            }
        }
        return read;
    }
}
