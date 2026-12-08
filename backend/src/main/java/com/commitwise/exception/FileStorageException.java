package com.commitwise.exception;

/**
 * Thrown when a text-file store cannot read or write its data. A failed
 * write must surface loudly so data is never silently lost.
 */
public class FileStorageException extends CommitWiseException {

    private final String fileName;

    public FileStorageException(String message, String fileName, Throwable cause) {
        super(message + " (file: " + fileName + ")");
        this.fileName = fileName;
    }

    public String getFileName() {
        return fileName;
    }
}
