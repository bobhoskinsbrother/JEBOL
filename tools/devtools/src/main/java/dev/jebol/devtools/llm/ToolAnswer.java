package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

record ToolAnswer(String text, Optional<String> picture) {

    private static final String PICTURE_TYPE = "image/png";

    static ToolAnswer said(String text) {
        return new ToolAnswer(text, Optional.empty());
    }

    static ToolAnswer shown(String text, String pictureInBase64) {
        return new ToolAnswer(text, Optional.of(pictureInBase64).filter(data -> !data.isEmpty()));
    }

    Message describe() {
        List<Message> content = new ArrayList<>();
        content.add(Message.empty().with("type", "text").with("text", text));
        picture.ifPresent(data -> content.add(Message.empty()
                .with("type", "image").with("data", data).with("mimeType", PICTURE_TYPE)));
        return Message.empty().with("content", content);
    }
}
