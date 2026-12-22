package org.jebol.domain.value;

import java.util.List;
import java.util.stream.Collectors;

public final class EmailValue extends AnyStringValue {

    private static final char SEPARATES_USER_FROM_HOST = '@';

    public static final AnyStringDatatype TYPE = new AnyStringDatatype("email") {

        @Override
        public AnyStringValue wrap(StringStorage storage, int index) {
            return new EmailValue(storage, index);
        }

        @Override
        protected Value build(Conversion asking, Value from, Maker maker) {
            return from instanceof AnyBlockValue parts
                    ? addressBuiltFrom(parts)
                    : super.build(asking, from, maker);
        }

        private Value addressBuiltFrom(AnyBlockValue parts) {
            List<Value> written = parts.remaining();
            if (written.isEmpty()) {
                throw refuse(parts);
            }
            String user = Lists.first(written).runTogether();
            if (written.size() == 1) {
                return EmailValue.of(user);
            }
            String host = written.subList(1, written.size()).stream()
                    .map(Value::runTogether)
                    .collect(Collectors.joining("."));
            return EmailValue.of(user + SEPARATES_USER_FROM_HOST + host);
        }
    };

    EmailValue(StringStorage storage, int index) {
        super(storage, index);
    }

    public static EmailValue of(String address) {
        return new EmailValue(StringStorage.of(address), 1);
    }

    @Override
    public Datatype datatype() {
        return TYPE;
    }

    @Override
    EmailValue makeSameKindOver(StringStorage storage, int index) {
        return new EmailValue(storage, index);
    }

    @Override
    public String mold() {
        return moldUnlessItFailsToReadBack(SEPARATES_USER_FROM_HOST);
    }

    public Value user() {
        String whole = head().text();
        int at = whole.indexOf(SEPARATES_USER_FROM_HOST);
        return StringValue.of(at < 0 ? whole : whole.substring(0, at));
    }

    public Value host() {
        String whole = head().text();
        int at = whole.indexOf(SEPARATES_USER_FROM_HOST);
        return at < 0 ? NoneValue.none() : StringValue.of(whole.substring(at + 1));
    }

    public void rewriteUserAs(String replacement) {
        String whole = text();
        int at = whole.indexOf(SEPARATES_USER_FROM_HOST);
        replaceEverythingWith(replacement + (at < 0 ? "" : whole.substring(at)));
    }

    public void rewriteHostAs(String replacement) {
        String whole = text();
        int at = whole.indexOf(SEPARATES_USER_FROM_HOST);
        replaceEverythingWith(at < 0
                ? whole + SEPARATES_USER_FROM_HOST + replacement
                : whole.substring(0, at + 1) + replacement);
    }

    private void replaceEverythingWith(String rebuilt) {
        StringStorage storage = storage();
        while (storage.length() > 0) {
            storage.removeAt(1);
        }
        rebuilt.codePoints().forEach(storage::append);
    }
}
