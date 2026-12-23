package io.github.mtaneja29.ecrp.service;

/** Thrown when a customer does not exist, or has no score yet. */
public class CustomerNotFoundException extends RuntimeException {

    public CustomerNotFoundException(String message) {
        super(message);
    }
}
