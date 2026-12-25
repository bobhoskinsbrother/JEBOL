package org.jebol.devtools.llm;

record SourceLine(int number, String text) {

    String describe() {
        return "line " + number + ": " + text;
    }
}
