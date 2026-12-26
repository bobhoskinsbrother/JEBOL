package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public record ConnectingFile(Path file) {

    private static final String NAME = ".mcp.json";
    private static final String SERVERS = "mcpServers";
    private static final String OURS = "jebol";

    public static ConnectingFile in(Path app) {
        return new ConnectingFile(app.resolve(NAME));
    }

    public Optional<String> explainWhyNotWritten(List<String> devtools) {
        Message server = Message.empty().with("command", devtools.getFirst())
                .with("args", Stream.concat(devtools.stream().skip(1), Stream.of("mcp")).toList());
        try {
            Message before = Files.isRegularFile(file) ? Message.read(Files.readString(file)) : Message.empty();
            Message after = before.with(SERVERS, before.part(SERVERS).with(OURS, server));
            if (!after.write().equals(before.write())) {
                Files.writeString(file, new IndentedJson().write(after));
            }
            return Optional.empty();
        } catch (IllegalArgumentException unread) {
            return Optional.of(file + " was left as it is, because it cannot be read: " + unread.getMessage()
                    + "\nFor an LLM to connect, it needs:\n" + new IndentedJson().write(
                            Message.empty().with(SERVERS, Message.empty().with(OURS, server))));
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }
}
