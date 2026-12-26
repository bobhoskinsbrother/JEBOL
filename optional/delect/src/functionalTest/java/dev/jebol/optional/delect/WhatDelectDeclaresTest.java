package dev.jebol.optional.delect;

import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.Parameter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class WhatDelectDeclaresTest {

    @Test
    @DisplayName("delect takes a dialect, an input and an output, and /in takes a block of objects")
    void declaresItsParameters() {
        DelectNative delect = new DelectNative();

        assertThat(delect.nativeName()).isEqualTo("delect");
        assertThat(delect.parametersAsWritten()).containsExactly(
                Parameter.of("dialect", Set.of(ObjectValue.TYPE)),
                Parameter.of("input", Set.of(BlockValue.TYPE)),
                Parameter.of("output", Set.of(BlockValue.TYPE)),
                Parameter.belongTo("in", "where", Set.of(BlockValue.TYPE)));
        assertThat(delect.refinementsDeclaredApart()).containsExactlyInAnyOrder("in", "all");
    }
}
