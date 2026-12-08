package com.commitwise.storage;

import com.commitwise.exception.FileStorageException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;

class TextRecordIOTest {

    @TempDir
    Path tempDir;

    @Test
    void roundTripsRecordsThroughTheFile() {
        Path file = tempDir.resolve("round.txt");
        String[] lines = {"a|1", "b|2", "c|3"};
        TextRecordIO.writeRecords(file, lines, lines.length);

        StringBuilder read = new StringBuilder();
        TextRecordIO.readRecords(file, line -> read.append(line).append('\n'));
        assertThat(read.toString()).isEqualTo("a|1\nb|2\nc|3\n");
    }

    @Test
    void missingFileIsNotAnErrorOnFirstStart() {
        Path file = tempDir.resolve("does-not-exist.txt");
        StringBuilder read = new StringBuilder();
        TextRecordIO.readRecords(file, line -> read.append(line));
        assertThat(read).isEmpty();
        assertThat(Files.exists(file)).isFalse();
    }

    @Test
    void blankLinesAreIgnoredAndPartialLinesAreReportedCorrupt() {
        Path file = tempDir.resolve("messy.txt");
        write(file, "1|ok\n\n   \n2|too|many|fields\n3|ok-too\n");
        StringBuilder ok = new StringBuilder();
        TextRecordIO.readRecords(file, line -> {
            if (TextRecordIO.splitFields(line, 2) != null) {
                ok.append(line).append('\n');
            }
        });
        assertThat(ok.toString()).isEqualTo("1|ok\n3|ok-too\n");
    }

    @Test
    void corruptFieldCountYieldsNullInsteadOfThrowing() {
        assertThat(TextRecordIO.splitFields("1|2|3", 2)).isNull();
        assertThat(TextRecordIO.splitFields("1|2", 2)).isNotNull();
    }

    @Test
    void escapedSeparatorsSurviveTheRoundTrip() {
        String merchant = "Shop | with pipe";
        String escaped = TextRecordIO.join("42", merchant);
        String[] fields = TextRecordIO.splitFields(escaped, 2);
        assertThat(TextRecordIO.unescape(fields[1])).isEqualTo(merchant);
    }

    @Test
    void unwritableTargetSurfacesFileStorageException() throws IOException {
        // The target path itself is a directory, so the atomic move that
        // finalises the write must fail with FileStorageException.
        Path file = tempDir.resolve("data.txt");
        Files.createDirectory(file);
        assertThatThrownBy(() -> TextRecordIO.writeRecords(file, new String[] {"x"}, 1))
                .isInstanceOf(FileStorageException.class);
    }

    @Test
    void writeIsAtomicAndLeavesNoTempFileBehind() {
        Path file = tempDir.resolve("atomic.txt");
        TextRecordIO.writeRecords(file, new String[] {"one"}, 1);
        assertThat(Files.exists(tempDir.resolve("atomic.txt.tmp"))).isFalse();
        assertThat(Files.exists(file)).isTrue();
    }

    private static void write(Path file, String content) {
        try {
            Files.writeString(file, content);
        } catch (IOException e) {
            fail("test setup failed: " + e.getMessage());
        }
    }
}
