package io.github.mtaneja29.ecrp.service;

/** Thrown when the ML service gave no usable answer. The message is safe to show to users. */
public class MlServiceException extends RuntimeException {

    public MlServiceException(String message) {
        super(message);
    }

    public MlServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
