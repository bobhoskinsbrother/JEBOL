package dev.jebol.domain.eval;

import dev.jebol.domain.eval.ports.Ports;
import dev.jebol.domain.host.DigestPort;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.MachinePort;
import dev.jebol.domain.value.Construction;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.Maker;
import dev.jebol.domain.value.MapValue;

import java.util.Set;

public final class Boot {

    private final MachinePort machine;
    private final BootDeclarations bootDeclarations = new BootDeclarations();
    private final MapValue registeredStructLayouts = MapValue.empty();
    private final MakingWithoutEvaluating withoutEvaluating = new MakingWithoutEvaluating(registeredStructLayouts);
    private final GrantedServices grantedServices = new GrantedServices();
    private final DigestPort digests;
    private final Encodings encodings;
    private final Ports ports;
    private final LocalFileConvention localFileConvention;

    private Boot(MachinePort machine, DigestPort digests, BootSources sources) {
        this.machine = machine;
        this.digests = digests;
        this.encodings = new Encodings(digests);
        this.ports = new Ports(grantedServices, digests);
        this.localFileConvention = LocalFileConvention.forSeparator(machine.fileSeparator());
        bootDeclarations.useErrorCatalogue(sources.errorCatalogue());
        bootDeclarations.useDatatypeSpecs(sources.datatypeSpecs());
        bootDeclarations.useOperatorTable(sources.operatorTable());
        bootDeclarations.useFunctionDeclarations(String.join("\n", sources.functionDeclarations()));
        ports.useModeTable(sources.modeTable());
    }

    public static Boot makeStandard(MachinePort machine, DigestPort digests, BootSources sources) {
        return new Boot(machine, digests, sources);
    }

    public static Boot makeStandard(
            MachinePort machine, DigestPort digests, BootSources sources, Set<HostService> granted) {
        Boot boot = makeStandard(machine, digests, sources);
        boot.grantOnly(granted);
        return boot;
    }

    public GrantedServices grantedServices() {
        return grantedServices;
    }

    public void grantOnly(Set<HostService> granted) {
        grantedServices.grantOnly(granted);
    }

    public void markOnlyUnavailable(Set<HostService> unavailable) {
        grantedServices.markOnlyUnavailable(unavailable);
    }

    public void useHostName(String name) {
        grantedServices.useHostName(name);
    }

    public SystemObject start() {
        LibContext lib = new LibContext(
                bootDeclarations, grantedServices, ports, encodings, localFileConvention);
        return new SystemObject(lib, bootDeclarations, ports, encodings, registeredStructLayouts, machine);
    }

    public Ports ports() {
        return ports;
    }

    public void connectTracing(Evaluator evaluator) {
        evaluator.tracing().writeTo(evaluator::findOutput);
        evaluator.tracing().readFunctionWordsWith(bootDeclarations::listFunctionWords);
    }

    public Construction construction() {
        return withoutEvaluating;
    }

    public Maker makeMakerFor(Evaluator evaluator, Context where) {
        return new InterpreterMaker(evaluator, where, withoutEvaluating);
    }
}
