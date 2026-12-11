package org.jebol.domain.host;

public enum TouchTarget {

    LAYOUT("layout"),
    REACH("reach");

    private final String word;

    TouchTarget(String word) {
        this.word = word;
    }

    public String word() {
        return word;
    }
}
