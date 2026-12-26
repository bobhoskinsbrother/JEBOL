package org.jebol.application;

import org.jebol.domain.eval.Binder;
import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.ErrorCategory;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.UrlValue;
import org.jebol.domain.value.Value;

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
