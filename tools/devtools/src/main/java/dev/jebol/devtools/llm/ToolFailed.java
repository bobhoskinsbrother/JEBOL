package dev.jebol.devtools.llm;

public class ToolFailed extends RuntimeException {

    private static final long serialVersionUID = 1L;

    ToolFailed(String why) {
        super(why);
    }
}
