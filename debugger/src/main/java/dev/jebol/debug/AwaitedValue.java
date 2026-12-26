package dev.jebol.debug;

import dev.jebol.domain.eval.QuitRequested;
import dev.jebol.domain.eval.Stopped;
import dev.jebol.domain.eval.watch.PausedCall;

import java.util.Optional;
import java.util.function.Function;

final class AwaitedValue<T> {

    private final Function<PausedCall, Optional<T>> question;
    private final Answer<T> answer;

    AwaitedValue(Function<PausedCall, Optional<T>> question, Answer<T> answer) {
        this.question = question;
        this.answer = answer;
    }

    boolean isAnsweredIn(PausedCall call) {
        try {
            Optional<T> given = question.apply(call);
            given.ifPresent(answer::gave);
            return given.isPresent();
        } catch (QuitRequested | Stopped | Error ending) {
            answer.refused(ending);
            throw ending;
        } catch (RuntimeException failed) {
            answer.refused(failed);
            return true;
        }
    }

    void refuse(String why) {
        answer.refused(new IllegalStateException(why));
    }
}
