package org.jebol.adapter.web;

import org.jebol.domain.host.LocationMoves;
import org.jebol.domain.host.LocationPort;
import org.jebol.domain.host.LocationPrecision;
import org.jebol.domain.host.LocationRequest;
import org.jebol.domain.host.LocationWatch;
import org.jebol.domain.host.Position;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageLocationTest {

    private static final LocationRequest COARSE = new LocationRequest(LocationPrecision.COARSE, false);
    private static final LocationRequest FINE = new LocationRequest(LocationPrecision.FINE, false);

    private final AScriptedPage page = new AScriptedPage();
    private final PageLocation location = new PageLocation(page);

    private static final class Heard implements LocationMoves {

        private final List<String> moves = new ArrayList<>();

        @Override
        public void moved(Position position) {
            moves.add("moved " + position.latitude());
        }

        @Override
        public void lost(String because) {
            moves.add("lost " + because);
        }
    }

    @Test
    @DisplayName("read asks the page for high accuracy when fine, with the timeout in milliseconds")
    void readAsks() {
        page.answering("""
                {"ask":1,"answer":"given","latitude":"52.5","longitude":"13.4","accuracy":"20","time":"1796640669000"}""");

        location.read(FINE, Duration.ofSeconds(30));

        assertThat(page.writeLastAsk()).isEqualTo("""
                {"type":"ask","ask":1,"kind":"location-read","gesture":false,"fine":true,"timeout":30000}""");
    }

    @Test
    @DisplayName("the page's position is read, with no altitude when the browser gives none, and precision fine")
    void readsPosition() {
        page.answering("""
                {"ask":1,"answer":"given","latitude":"52.5163","longitude":"13.3777","accuracy":"20.5","time":"1796640669000"}""");

        Position here = location.read(COARSE, Duration.ofSeconds(30));

        assertThat(here.latitude()).isEqualTo(52.5163);
        assertThat(here.longitude()).isEqualTo(13.3777);
        assertThat(here.accuracy()).isEqualTo(20.5);
        assertThat(here.altitude()).isEmpty();
        assertThat(here.time().toInstant().toEpochMilli()).isEqualTo(1796640669000L);
        assertThat(here.precision()).isEqualTo(LocationPrecision.FINE);
    }

    @Test
    @DisplayName("an altitude the browser gives is read")
    void readsAltitude() {
        page.answering("""
                {"ask":1,"answer":"given","latitude":"1","longitude":"2","accuracy":"3","altitude":"34.5","time":"0"}""");

        assertThat(location.read(COARSE, Duration.ofSeconds(1)).altitude()).hasValue(34.5);
    }

    @Test
    @DisplayName("the user saying no is the user's refusal, the browser's timeout a timeout, and no position location off")
    void failures() {
        page.answering("""
                {"ask":1,"answer":"declined"}""");
        assertThatThrownBy(() -> location.read(COARSE, Duration.ofSeconds(1)))
                .isInstanceOf(LocationPort.RefusedByUser.class);
        page.answering("""
                {"ask":2,"answer":"given","timedOut":"yes"}""");
        assertThatThrownBy(() -> location.read(COARSE, Duration.ofSeconds(1)))
                .isInstanceOf(LocationPort.TimedOut.class);
        page.answering("""
                {"ask":3,"answer":"refused","why":"location is off"}""");
        assertThatThrownBy(() -> location.read(COARSE, Duration.ofSeconds(1)))
                .isInstanceOf(LocationPort.Unreachable.class).hasMessage("location is off");
    }

    @Test
    @DisplayName("a watch hears its first position, each move the page tells, the loss, and stop asks the page to stop")
    void watches() {
        page.answering("""
                {"ask":1,"answer":"given","watch":7,"latitude":"1.5","longitude":"2","accuracy":"3","time":"0"}""");
        Heard heard = new Heard();

        LocationWatch watch = location.watch(FINE, heard);
        location.take(new PageEvent("""
                {"type":"location-moved","watch":7,"latitude":"2.5","longitude":"2","accuracy":"3","time":"0"}"""));
        location.take(new PageEvent("""
                {"type":"location-moved","watch":8,"latitude":"9.5","longitude":"2","accuracy":"3","time":"0"}"""));
        location.take(new PageEvent("""
                {"type":"location-lost","watch":7}"""));

        assertThat(heard.moves).containsExactly("moved 1.5", "moved 2.5", "lost location is off");
        page.answering("""
                {"ask":2,"answer":"given"}""");
        watch.stop();
        assertThat(page.writeLastAsk()).isEqualTo("""
                {"type":"ask","ask":2,"kind":"location-stop","gesture":false,"watch":7}""");
    }
}
