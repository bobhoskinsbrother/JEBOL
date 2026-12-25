package org.jebol.devtools.llm;

import org.jebol.debug.dap.Message;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

record Tool(String name, String title, String description, List<Argument> arguments, boolean readsOnly,
            Function<Message, ToolAnswer> work) {

    static Tool named(String name, String title, String description) {
        return new Tool(name, title, description, List.of(), false, given -> ToolAnswer.said(""));
    }

    Tool taking(Argument argument) {
        return new Tool(name, title, description,
                Stream.concat(arguments.stream(), Stream.of(argument)).toList(), readsOnly, work);
    }

    Tool onlyReading() {
        return new Tool(name, title, description, arguments, true, work);
    }

    Tool doing(Function<Message, String> asked) {
        return showing(asked.andThen(ToolAnswer::said));
    }

    Tool showing(Function<Message, ToolAnswer> asked) {
        return new Tool(name, title, description, arguments, readsOnly, asked);
    }

    ToolAnswer use(Message given) {
        checkArguments(given);
        return work.apply(given);
    }

    private void checkArguments(Message given) {
        List<String> known = arguments.stream().map(Argument::name).toList();
        given.fields().keySet().stream().filter(name -> !known.contains(name)).findFirst().ifPresent(unknown -> {
            throw new ToolFailed(name + " does not take " + unknown + ". It takes "
                    + (known.isEmpty() ? "nothing" : String.join(", ", known)));
        });
        arguments.forEach(argument -> argument.check(name, given));
    }

    Message describe() {
        Message properties = Message.empty();
        for (Argument argument : arguments) {
            properties = properties.with(argument.name(), argument.describe());
        }
        Message schema = Message.empty().with("type", "object").with("properties", properties);
        List<String> needed = arguments.stream().filter(Argument::isNeeded).map(Argument::name)
                .collect(Collectors.toList());
        return Message.empty()
                .with("name", name)
                .with("title", title)
                .with("description", description)
                .with("inputSchema", (needed.isEmpty() ? schema : schema.with("required", needed))
                        .with("additionalProperties", false))
                .with("annotations", Message.empty().with("readOnlyHint", readsOnly).with("openWorldHint", false));
    }
}
