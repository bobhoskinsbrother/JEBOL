package dev.jebol.application;

import dev.jebol.domain.eval.Binder;
import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.ErrorCategory;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;

final class UrlFetching {

    private static final String ADDRESS = "address";
    private static final String READING = "answer: read/all address reduce [answer/1 to binary! any [answer/3 #{}]]";
    private static final int FIRST_FAILING_STATUS = 400;
    private static final List<Long> STATUSES_OF_NO_SUCH_FILE = List.of(404L, 410L);

    private final Evaluator evaluator;
    private final Context library;

    UrlFetching(Evaluator evaluator, Context library) {
        this.evaluator = evaluator;
        this.library = library;
    }

    Optional<byte[]> fetch(String url) {
        Context asking = Context.makeChildOf(library);
        asking.register(ADDRESS, UrlValue.of(url));
        asking.register("answer");
        AnyBlockValue reading = evaluator.read(READING).values().orElseThrow();
        List<Value> answer = ((AnyBlockValue) evaluator.evaluateOrRaise(
                Binder.bindAndDefine(reading, asking, library), asking)).remaining();
        long status = ((IntegerValue) answer.get(0)).magnitude();
        if (STATUSES_OF_NO_SUCH_FILE.contains(status)) {
            return Optional.empty();
        }
        if (status >= FIRST_FAILING_STATUS) {
            throw new Raised(ErrorValue.of(ErrorCategory.ACCESS, "cannot-open",
                    "the server would not give " + url, UrlValue.of(url), IntegerValue.of(status)));
        }
        return Optional.of(((BinaryValue) answer.get(1)).readBytesFromHere());
    }
}
