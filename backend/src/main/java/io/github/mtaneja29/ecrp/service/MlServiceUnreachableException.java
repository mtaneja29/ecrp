package io.github.mtaneja29.ecrp.service;

/** Thrown when the ML service did not answer at all: it is down, or it took too long. */
public class MlServiceUnreachableException extends MlServiceException {

    public MlServiceUnreachableException(Throwable cause) {
        super("the ML service is unreachable - is it running?", cause);
    }
}
