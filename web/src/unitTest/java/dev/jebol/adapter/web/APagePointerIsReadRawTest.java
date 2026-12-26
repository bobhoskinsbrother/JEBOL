package dev.jebol.adapter.web;

import dev.jebol.domain.host.PointerButton;
import dev.jebol.domain.host.PointerChange;
import dev.jebol.domain.host.PointerReport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class APagePointerIsReadRawTest {

    @Test
    @DisplayName("a finger's press is read with its id, time, place, button, touch and keys")
    void aFingersPress() {
        PageEvent said = new PageEvent("""
                {"type":"pointer","change":"down","id":3,"at":1200,"across":10,"down":20,\
                "button":"main","pointer":"touch","control":0,"shift":1}""");

        assertThat(said.readPointer()).contains(new PointerReport(PointerChange.DOWN, 3, 1_200, 10, 20,
                PointerButton.MAIN, true, false, true));
    }

    @ParameterizedTest(name = "a change {0} is {1}")
    @CsvSource({"down, DOWN", "move, MOVE", "up, UP", "cancel, CANCEL"})
    @DisplayName("each change is read")
    void eachChange(String spelled, PointerChange change) {
        PageEvent said = new PageEvent("""
                {"type":"pointer","change":"%s","id":1,"at":5,"across":1,"down":2,\
                "button":"main","pointer":"mouse","control":0,"shift":0}""".formatted(spelled));

        assertThat(said.readPointer()).map(PointerReport::change).contains(change);
    }

    @ParameterizedTest(name = "a button {0} is {1}")
    @CsvSource({"main, MAIN", "secondary, SECONDARY", "middle, MIDDLE"})
    @DisplayName("each button is read")
    void eachButton(String spelled, PointerButton button) {
        PageEvent said = new PageEvent("""
                {"type":"pointer","change":"down","id":1,"at":5,"across":1,"down":2,\
                "button":"%s","pointer":"mouse","control":1,"shift":0}""".formatted(spelled));

        assertThat(said.readPointer()).map(PointerReport::button).contains(button);
        assertThat(said.readPointer()).map(PointerReport::control).contains(true);
    }

    @Test
    @DisplayName("a pointer missing its place is nothing")
    void aPointerMissingItsPlace() {
        PageEvent said = new PageEvent("""
                {"type":"pointer","change":"down","id":1,"at":5,"button":"main","pointer":"mouse"}""");

        assertThat(said.readPointer()).isEmpty();
    }

    @Test
    @DisplayName("something that is not a pointer is nothing")
    void somethingElse() {
        assertThat(new PageEvent("""
                {"type":"key","code":65}""").readPointer()).isEmpty();
    }
}
