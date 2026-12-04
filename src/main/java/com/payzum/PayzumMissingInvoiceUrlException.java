package com.payzum;

/**
 * A create succeeded but carries no checkout URL.
 *
 * <p>The draft still exists — the gateway may have no checkout base configured —
 * so read it by payment id instead of treating this as a total failure.
 */
public final class PayzumMissingInvoiceUrlException extends PayzumException {

    private static final long serialVersionUID = 1L;

    private final String paymentId;

    /**
     * Creates the exception.
     *
     * @param paymentId the payment id, when the response carried one
     */
    public PayzumMissingInvoiceUrlException(final String paymentId) {
        super(paymentId == null
                ? "payzum: invoice has no invoice_url"
                : "payzum: invoice has no invoice_url (payment_id " + paymentId + ")");
        this.paymentId = paymentId;
    }

    /**
     * The payment id, when the response carried one.
     *
     * @return the id, or null
     */
    public String paymentId() {
        return paymentId;
    }
}
