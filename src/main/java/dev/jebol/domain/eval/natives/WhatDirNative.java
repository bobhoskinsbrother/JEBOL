package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.FileValue;

import java.util.List;

public class WhatDirNative extends HostNative {

    public WhatDirNative(GrantedServices granted) {
        super(granted);
    }

    @Override
    public String nativeName() {
        return "what-dir";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of();
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            granted.require(HostService.WORKING_DIRECTORY);
            return runThroughFileSystem(() ->
                    FileValue.of(evaluator.ports().files().workingDirectory()));
        };
    }
}
