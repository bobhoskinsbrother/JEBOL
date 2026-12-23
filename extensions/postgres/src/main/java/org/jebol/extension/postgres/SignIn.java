package org.jebol.extension.postgres;

import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.Value;

import java.util.List;

record SignIn(String user, String password) {

    static SignIn from(List<Value> given) {
        if (given.size() == 2 && given.get(0) instanceof AnyStringValue user && !user.text().isEmpty()
                && given.get(1) instanceof AnyStringValue password) {
            return new SignIn(user.text(), password.text());
        }
        throw PostgresFailure.cannotConnect("/with takes a block of two strings, a user and a password");
    }

    @Override
    public String toString() {
        return user;
    }
}
