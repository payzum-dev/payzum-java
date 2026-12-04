package com.payzum;

/** Base class for everything this SDK throws. */
public class PayzumException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message human-readable description
     */
    public PayzumException(final String message) {
        super(message);
    }

    /**
     * Creates the exception with a cause.
     *
     * @param message human-readable description
     * @param cause   the underlying failure
     */
    public PayzumException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
