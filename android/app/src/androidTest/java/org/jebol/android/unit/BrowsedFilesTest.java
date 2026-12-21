package org.jebol.android.unit;

import android.content.Context;
import android.net.Uri;
import androidx.test.platform.app.InstrumentationRegistry;
import org.jebol.adapter.android.BrowsedFiles;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BrowsedFilesTest {

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test
    @DisplayName("forgetting the copies offered to a viewer leaves the app's original file intact")
    void onlyTheCopiesDisappear() throws IOException {
        Path original = Files.createTempFile(context.getFilesDir().toPath(), "original", ".txt");
        try {
            byte[] contents = {65, 66};
            Files.write(original, contents);
            Uri first = BrowsedFiles.offer(context, "note.txt", Files.readAllBytes(original));
            Uri second = BrowsedFiles.offer(context, "note.txt", new byte[] {67});
            assertThat(read(first)).containsExactly(contents);
            assertThat(read(second)).containsExactly(67);

            BrowsedFiles.forgetAll(context);

            assertThatThrownBy(() -> read(first)).isInstanceOf(FileNotFoundException.class);
            assertThatThrownBy(() -> read(second)).isInstanceOf(FileNotFoundException.class);
            assertThat(Files.readAllBytes(original)).containsExactly(contents);
        } finally {
            Files.deleteIfExists(original);
        }
    }

    private byte[] read(Uri offered) throws IOException {
        try (InputStream input = context.getContentResolver().openInputStream(offered)) {
            assertThat(input).isNotNull();
            return input.readAllBytes();
        }
    }
}
