package org.jebol.debug.dap;

import org.jebol.domain.value.Lists;

import java.io.IOException;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.UnaryOperator;

public final class EditorsNames {

    private final String folder;
    private final Function<String, Optional<String>> findFolderIn;
    private volatile Optional<String> editorsFolder = Optional.empty();

    public EditorsNames(String folder, Function<String, Optional<String>> findFolderIn) {
        this.folder = folder;
        this.findFolderIn = findFolderIn;
    }

    static EditorsNames unchanged() {
        return new EditorsNames("", path -> Optional.empty());
    }

    public void passOnRequests(MessageStream editor, MessageStream app) throws IOException {
        passOn(editor, app, this::useAppNames);
    }

    public void passOnAnswers(MessageStream app, MessageStream editor) throws IOException {
        passOn(app, editor, this::useEditorNames);
    }

    private static void passOn(MessageStream from, MessageStream to, UnaryOperator<Message> rename)
            throws IOException {
        for (Optional<Message> next = from.read(); next.isPresent(); next = from.read()) {
            to.send(rename.apply(next.get()).write());
        }
    }

    Message useAppNames(Message request) {
        Message asked = request.part("arguments");
        Message source = asked.part("source");
        return source.text("path").flatMap(this::findAppName)
                .map(path -> request.with("arguments", asked.with("source", source.with("path", path))))
                .orElse(request);
    }

    private Optional<String> findAppName(String path) {
        Optional<String> named = findFolderIn.apply(path);
        if (named.isEmpty()) {
            return Optional.empty();
        }
        editorsFolder = named;
        return Optional.of(folder + path.substring(named.get().length()));
    }

    Message useEditorNames(Message answer) {
        Message body = answer.part("body");
        if (editorsFolder.isEmpty() || !body.fields().containsKey("stackFrames")) {
            return answer;
        }
        return answer.with("body", body.with("stackFrames",
                body.parts("stackFrames").stream().map(this::renameFrame).collect(Lists.snapshot())));
    }

    private Message renameFrame(Message frame) {
        Message source = frame.part("source");
        return source.text("path").filter(path -> path.startsWith(folder))
                .map(path -> frame.with("source", source.with("path",
                        editorsFolder.orElse(folder) + path.substring(folder.length()))))
                .orElse(frame);
    }
}
