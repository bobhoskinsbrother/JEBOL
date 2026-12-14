package org.jebol.ios;

import org.teavm.extension.spi.substitution.SimpleSubstitutionPolicy;
import org.teavm.extension.spi.substitution.SubstitutionSink;

public class NativeSubstitutions extends SimpleSubstitutionPolicy {

    @Override
    public void contribute(SubstitutionSink sink) {
        sink.selectClasses(inPackage("javax.crypto", true))
                .packagePrefix("org.teavm.classlib.")
                .simpleNamePrefix("T");
        sink.selectClasses(named("java.security.InvalidKeyException"))
                .packagePrefix("org.teavm.classlib.")
                .simpleNamePrefix("T");
    }
}
