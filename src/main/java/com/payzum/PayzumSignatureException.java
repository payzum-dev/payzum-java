package com.payzum;

/**
 * A webhook signature did not verify.
 *
 * <p>An exception and never a boolean: a boolean can be ignored by accident,
 * which is exactly how an unsigned callback ends up fulfilling an order.
 */
public final class PayzumSignatureException extends PayzumException {

    private static final long serialVersionUID = 1L;

    /** No signature header was present. */
    public static final String MISSING_HEADER = "missing_header";

    /** The signature did not match. */
    public static final String BAD_SIGNATURE = "bad_signature";

    /** The signature was valid but the event is outside the replay window. */
    public static final String STALE_EVENT = "stale_event";

    /** The body carried no usable timestamp or could not be parsed. */
    public static final String MALFORMED_PAYLOAD = "malformed_payload";

    private final String reason;

    /**
     * Creates the exception.
     *
     * @param reason  one of the four documented reasons
     * @param message what to check
     */
    public PayzumSignatureException(final String reason, final String message) {
        super("payzum webhook signature: " + reason + ": " + message);
        this.reason = reason;
    }

    /**
     * The failure reason.
     *
     * @return one of the four constants on this class
     */
    public String reason() {
        return reason;
    }
}
