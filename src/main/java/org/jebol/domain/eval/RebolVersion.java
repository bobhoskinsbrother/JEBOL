package org.jebol.domain.eval;

import org.jebol.domain.value.Context;
import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.Molder;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.TimeValue;
import org.jebol.domain.value.TupleValue;
import org.jebol.domain.value.WordValue;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.ServiceLoader;

public final class RebolVersion {

    public static final String TEXT = Molder.form(number());
    private static final String CORE = "Core";
    private static final DateValue BUILT = buildDate();

    private RebolVersion() {
    }

    private static final class ProductFoundOncePerProcess {
        static final String NAME = findOnClasspath();
    }

    private static String findOnClasspath() {
        for (OptionalProduct product : ServiceLoader.load(OptionalProduct.class)) {
            return product.name();
        }
        return CORE;
    }

    static String product() {
        return ProductFoundOncePerProcess.NAME;
    }

    public static TupleValue number() {
        return TupleValue.of(3, 22, 5);
    }

    public static String identification() {
        return String.format("""
                REBOL/%s %s (JEBOL port)
                Build:        %s (%s, %s UTC)
                Copyright (c) 2012 REBOL Technologies
                Copyright (c) 2012-2026 Rebol Open Source Contributors
                Source:       https://github.com/bobhoskinsbrother/JEBOL\
                """, product(), TEXT, CoreBuild.TARGET, CoreBuild.COMPILER, Molder.form(BUILT));
    }

    static ObjectValue build() {
        Context build = Context.root();
        for (String field : List.of("os", "os-version", "abi", "sys", "arch", "libc", "vendor")) {
            build.register(field, WordValue.of("none"));
        }
        build.register("target", WordValue.of(CoreBuild.TARGET));
        build.register("compiler", WordValue.of(CoreBuild.COMPILER));
        build.register("date", BUILT);
        build.register("git", CoreBuild.REVISION.isEmpty() ? WordValue.of("none") : StringValue.of(CoreBuild.REVISION));
        return new ObjectValue(build);
    }

    private static DateValue buildDate() {
        LocalDateTime utc = LocalDateTime.ofEpochSecond(CoreBuild.EPOCH_SECONDS, 0, ZoneOffset.UTC);
        return DateValue.of(utc.getYear(), utc.getMonthValue(), utc.getDayOfMonth(),
                TimeValue.ofNanoseconds(utc.toLocalTime().toNanoOfDay()));
    }
}
