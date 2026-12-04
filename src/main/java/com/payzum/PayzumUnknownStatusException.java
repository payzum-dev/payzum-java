package com.payzum;

/**
 * The API sent a status this SDK version does not know.
 *
 * <p>Deliberately not a validation error: the caller's input is fine, the
 * server's vocabulary changed, and guessing would be worse than failing.
 */
public final class PayzumUnknownStatusException extends PayzumException {

    private static final long serialVersionUID = 1L;

    private final String surface;

    private final String value;

    /**
     * Creates the exception.
     *
     * @param surface "merchant" or "buyer"
     * @param value   the value the API sent
     */
    public PayzumUnknownStatusException(final String surface, final String value) {
        super("payzum: unknown " + surface + " status \"" + value + "\"");
        this.surface = surface;
        this.value = value;
    }

    /**
     * Which surface the value came from.
     *
     * @return the surface
     */
    public String surface() {
        return surface;
    }

    /**
     * The value the API sent.
     *
     * @return the value
     */
    public String value() {
        return value;
    }
}
