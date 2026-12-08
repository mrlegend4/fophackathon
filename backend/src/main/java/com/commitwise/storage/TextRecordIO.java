package com.commitwise.storage;

import com.commitwise.exception.FileStorageException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Consumer;

/**
 * Text-file record I/O used by every store. Records are single lines in a
 * pipe-delimited text file; blank and corrupt lines are skipped with a
 * warning instead of failing the whole load. Writes are atomic: the new
 * content goes to a temp file which is then moved over the target, so an
 * interrupted write can never truncate existing data.
 */
public final class TextRecordIO {

    private static final Logger log = LoggerFactory.getLogger(TextRecordIO.class);

    public static final String SEPARATOR = "|";

    private TextRecordIO() {
    }

    /**
     * Reads each non-blank line and hands it to the consumer. A missing
     * file is not an error (first start); unreadable files throw
     * FileStorageException.
     */
    public static void readRecords(Path file, Consumer<String> lineConsumer) {
        if (!Files.exists(file)) {
            return;
        }
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    lineConsumer.accept(line);
                }
            }
        } catch (IOException e) {
            throw new FileStorageException("Could not read data file", file.toString(), e);
        }
    }

    /**
     * Atomically replaces the file with the given lines. Writes to a temp
     * sibling first, then moves it into place.
     */
    public static void writeRecords(Path file, String[] lines, int lineCount) {
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            try (BufferedWriter writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                for (int i = 0; i < lineCount; i++) {
                    writer.write(lines[i]);
                    writer.newLine();
                }
            }
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException atomicUnsupported) {
                // Some filesystems cannot move atomically; a plain replace
                // is the fallback. Other failures propagate.
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new FileStorageException("Could not write data file", file.toString(), e);
        }
    }

    /** Escapes field content so delimiters cannot corrupt the layout. */
    public static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("|", "\\p").replace("\n", " ").replace("\r", " ");
    }

    /** Reverses {@link #escape}. */
    public static String unescape(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return value.replace("\\p", "|").replace("\\\\", "\\");
    }

    /**
     * Splits an escaped line into its fields. Returns null when the line
     * does not have the expected number of fields (corrupt record).
     */
    public static String[] splitFields(String line, int expectedFields) {
        String[] raw = line.split("\\" + SEPARATOR, -1);
        if (raw.length != expectedFields) {
            log.warn("Skipping corrupt record with {} of {} fields", raw.length, expectedFields);
            return null;
        }
        return raw;
    }

    public static String join(String... fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) {
                sb.append(SEPARATOR);
            }
            sb.append(escape(fields[i]));
        }
        return sb.toString();
    }
}
