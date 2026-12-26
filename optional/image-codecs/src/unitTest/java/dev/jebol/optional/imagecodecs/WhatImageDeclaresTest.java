package dev.jebol.optional.imagecodecs;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.ImageValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.WordValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class WhatImageDeclaresTest {

    @Test
    @DisplayName("IMAGE declares the refinements and arguments Rebol declares")
    void declaresWhatRebolDeclares() {
        ImageNative image = new ImageNative(new GrantedServices());

        assertThat(image.nativeName()).isEqualTo("image");
        assertThat(image.refinementsDeclaredApart()).isEqualTo(Set.of("load", "save", "frame", "as"));
        assertThat(image.parametersAsWritten()).isEqualTo(List.of(
                Parameter.belongTo("load", "src-file", Set.of(FileValue.TYPE, BinaryValue.TYPE)),
                Parameter.belongTo("save", "dst-file",
                        Set.of(NoneValue.TYPE, FileValue.TYPE, BinaryValue.TYPE)),
                Parameter.belongTo("save", "dst-image", Set.of(NoneValue.TYPE, ImageValue.TYPE)),
                Parameter.belongTo("frame", "num", Set.of(IntegerValue.TYPE)),
                Parameter.belongTo("as", "type", Set.of(WordValue.TYPE))));
    }
}
