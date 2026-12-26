package dev.jebol.domain.eval.ports;

import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.security.PolicyAccess;
import dev.jebol.domain.eval.security.PolicyEnforcement;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.Value;

import java.util.Arrays;
import java.util.Optional;
import java.util.function.Supplier;

public final class OpenFile {

    private final PortValue port;
    private final SeekableFilePort seekable;
    private final FilePort files;
    private final PolicyEnforcement policies;
    private final GrantedServices granted;

    public OpenFile(PortValue port, Evaluator evaluator, GrantedServices granted) {
        this.port = port;
        this.seekable = new SeekableFilePort(port);
        this.files = evaluator.ports().files();
        this.policies = evaluator.policies();
        this.granted = granted;
    }

    private void requireReadingFolder() {
        if (port.schemeName().equals("dir")) {
            policies.requireOpenFile(port, seekable.path(), PolicyAccess.READ);
        }
    }

    public long position() {
        refuseClosedPosition();
        return seekable.position();
    }

    public Value moveTo(long wanted) {
        refuseClosedPosition();
        granted.require(HostService.FILES);
        seekable.moveTo(Math.max(0, Math.min(wanted, measureWholeSize())));
        return port;
    }

    public Value moveBy(long steps) {
        return moveTo(seekable.position() + steps);
    }

    public Value movedToEnd() {
        return moveTo(measureWholeSize());
    }

    public boolean atItsEnd() {
        refuseClosedPosition();
        granted.require(HostService.FILES);
        requireReadingFolder();
        return answerAcrossHost(() -> seekable.atTail(files));
    }

    public boolean atItsHead() {
        return position() == 0;
    }

    public boolean pastItsEnd() {
        refuseClosedPosition();
        granted.require(HostService.FILES);
        return position() > measureWholeSize();
    }

    public Value measureLengthLeft() {
        refuseClosedPosition();
        granted.require(HostService.FILES);
        requireReadingFolder();
        return answerAcrossHost(() -> seekable.measureLengthLeft(files));
    }

    public Value write(Value data, Optional<Value> seek, Optional<Value> part,
                       boolean appending) {
        granted.require(HostService.FILES);
        if (port.isOpen()) {
            refuseWritingWhenOpenedOnlyToRead(EvaluationFailure.READ_ONLY);
        }
        policies.requireOpenFile(port, seekable.path(), PolicyAccess.WRITE);
        if (appending) {
            seekable.moveTo(wholeSizeEvenWhenClosed());
        }
        seek.filter(IntegerValue.class::isInstance)
                .ifPresent(at -> seekable.moveTo(((IntegerValue) at).magnitude()));
        byte[] octets = data.asOctets();
        byte[] kept = part.filter(IntegerValue.class::isInstance)
                .map(limit -> Arrays.copyOf(octets, (int) Math.max(0,
                        Math.min(((IntegerValue) limit).magnitude(), octets.length))))
                .orElse(octets);
        return answerAcrossHost(() -> {
            seekable.writeAt(files, kept);
            return FileValue.of(seekable.path());
        });
    }

    public Value append(Value data) {
        return write(data, Optional.empty(), Optional.empty(), true);
    }

    public Value truncateAtPosition() {
        refuseClosedPosition();
        refuseWritingWhenOpenedOnlyToRead(EvaluationFailure.WRITE_ERROR);
        granted.require(HostService.FILES);
        policies.requireOpenFile(port, seekable.path(), PolicyAccess.WRITE);
        return answerAcrossHost(() -> {
            String path = seekable.path();
            byte[] whole = files.readBytes(path);
            long keeping = Math.min(seekable.position(), whole.length);
            files.write(path, Arrays.copyOf(whole, (int) keeping));
            return port;
        });
    }

    private void refuseWritingWhenOpenedOnlyToRead(EvaluationFailure failure) {
        if (!seekable.canWriteThrough()) {
            throw Raised.of(failure, FileValue.of(seekable.path()));
        }
    }

    private long wholeSizeEvenWhenClosed() {
        return answerAcrossHost(() -> seekable.measureWholeSize(files))
                instanceof IntegerValue(long magnitude) ? magnitude : 0;
    }

    private long measureWholeSize() {
        granted.require(HostService.FILES);
        return ((IntegerValue) answerAcrossHost(() -> seekable.measureWholeSize(files))).magnitude();
    }

    private void refuseClosedPosition() {
        if (!port.isOpen()) {
            throw Raised.of(EvaluationFailure.NOT_OPEN, port);
        }
    }

    private <T> T answerAcrossHost(Supplier<T> crossing) {
        try {
            return crossing.get();
        } catch (FilePort.Denied denied) {
            throw denied.raise();
        }
    }
}
