package org.jebol.domain.value;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ComparingPositionedStringsTest {

    @Test
    @DisplayName("a comparison reads the live suffix of both strings after a change through an alias")
    void comparesFromEachPosition() {
        StringValue label = StringValue.of("1:Été🌞");
        AnyStringValue suffix = label.atIndex(3);
        AnyStringValue other = StringValue.of("!été🌞").atIndex(2);
        assertThat(suffix.equalsIgnoringCase(other)).isTrue();
        label.storage().set(6, '!');
        assertThat(suffix.equalsIgnoringCase(other)).isFalse();
        label.storage().removeAt(6);
        assertThat(suffix.equalsIgnoringCase(other)).isFalse();
        assertThat(suffix.equalsIgnoringCase(StringValue.of("ÉTÉ"))).isTrue();
    }
}
