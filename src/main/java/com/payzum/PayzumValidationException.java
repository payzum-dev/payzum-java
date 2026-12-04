package com.payzum;

/**
 * Raised locally, before any network call, when the caller's input cannot work.
 */
public final class PayzumValidationException extends PayzumException {

    private static final long serialVersionUID = 1L;

    private final String field;

    /**
     * Creates the exception.
     *
     * @param field   the offending argument
     * @param message what is wrong with it
     */
    public PayzumValidationException(final String field, final String message) {
        super(field + ": " + message);
        this.field = field;
    }

    /**
     * The offending argument.
     *
     * @return the field name
     */
    public String field() {
        return field;
    }
}
