package dev.jebol.ios;

import dev.jebol.domain.host.ClipboardPort;

import java.util.Optional;

final class IosClipboard implements ClipboardPort {

    private final NativeQuestions questions;

    IosClipboard(NativeQuestions questions) {
        this.questions = questions;
    }

    @Override
    public Optional<String> read() {
        NativeQuestions.Answer answer = askHost(NativeQuestions.CLIPBOARD_READ, "");
        return answer.status() == NativeQuestions.Status.GIVEN ? Optional.of(answer.text()) : Optional.empty();
    }

    @Override
    public boolean write(String text) {
        return askHost(NativeQuestions.CLIPBOARD_WRITE, text).status() == NativeQuestions.Status.GIVEN;
    }

    private NativeQuestions.Answer askHost(int kind, String question) {
        NativeQuestions.Answer answer = questions.ask(kind, question)
                .orElseThrow(() -> new Unreachable("no app is on screen to reach the clipboard through"));
        if (answer.status() == NativeQuestions.Status.REFUSED) {
            throw new Unreachable(answer.text());
        }
        return answer;
    }
}
