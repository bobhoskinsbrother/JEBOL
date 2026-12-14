package org.jebol.adapter.web;

import org.teavm.vm.spi.TeaVMHost;
import org.teavm.vm.spi.TeaVMPlugin;

public final class WebRuntimePlugin implements TeaVMPlugin {

    @Override
    public void install(TeaVMHost host) {
        host.add(new Utf8EncoderKeepsSurrogatePairsWhole());
    }
}
