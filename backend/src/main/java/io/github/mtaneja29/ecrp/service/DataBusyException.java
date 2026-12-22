package io.github.mtaneja29.ecrp.service;

/** Thrown when an upload, scan or clear is asked for while another one is still running. */
public class DataBusyException extends RuntimeException {

    public DataBusyException() {
        super("Another upload, scan or clear is still running. Please try again in a moment.");
    }
}
