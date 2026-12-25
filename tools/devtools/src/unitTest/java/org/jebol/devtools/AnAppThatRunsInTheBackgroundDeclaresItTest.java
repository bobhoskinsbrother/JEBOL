package org.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AnAppThatRunsInTheBackgroundDeclaresItTest {

    @Test
    @DisplayName("foreground-service and alarm are words uses reads, spelled as a script spells them")
    void usesReadsThem() {
        assertThat(Service.named("foreground-service")).contains(Service.FOREGROUND_SERVICE);
        assertThat(Service.named("alarm")).contains(Service.ALARM);
    }

    @Test
    @DisplayName("an app that uses foreground-service asks Android for a special-use foreground service and its notification")
    void foregroundServicePermissions() {
        assertThat(PackageAndroid.permissions(Map.of(Service.FOREGROUND_SERVICE, "Notes syncs while you're away")))
                .contains("""
                        android.permission.FOREGROUND_SERVICE" />""")
                .contains("android.permission.FOREGROUND_SERVICE_SPECIAL_USE")
                .contains("android.permission.POST_NOTIFICATIONS");
    }

    @Test
    @DisplayName("an app that uses alarm asks Android to set exact alarms")
    void alarmPermissions() {
        assertThat(PackageAndroid.permissions(Map.of(Service.ALARM, "Notes reminds you at the time you set")))
                .contains("android.permission.SCHEDULE_EXACT_ALARM");
    }

    @Test
    @DisplayName("the foreground service's stated purpose is the sentence from uses")
    void theServicesPurposeIsTheSentence() {
        assertThat(PackageAndroid.foregroundServicePurpose(Map.of(Service.FOREGROUND_SERVICE, "Notes syncs while you're away")))
                .contains("""
                        android:value="Notes syncs while you&apos;re away" tools:replace="android:value" />""");
        assertThat(PackageAndroid.foregroundServicePurpose(Map.of())).isEmpty();
    }
}
