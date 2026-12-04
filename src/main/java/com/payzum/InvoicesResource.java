package com.payzum;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * The buyer surface.
 *
 * <p>Its amounts are decimal strings end to end, which is what makes it the exact
 * source for a settled amount: the merchant surface may already have lost digits
 * upstream, because the gateway casts to double before serialising.
 */
public final class InvoicesResource {

    private static final Pattern INVOICE_ID = Pattern.compile("^pzi_[a-z0-9]{24,32}$");

    private final PayzumClient client;

    InvoicesResource(final PayzumClient client) {
        this.client = client;
    }

    /**
     * Read {@code GET /v1/invoices/{id}/status}. Unauthenticated.
     *
     * @param paymentId a Payzum payment id ({@code pzi_…})
     * @return the buyer-surface view
     * @throws PayzumValidationException      when the id is not shaped like a payment id
     * @throws PayzumUnknownStatusException   when the API sent a status this version does not know
     */
    public BuyerInvoice status(final String paymentId) {
        if (paymentId == null || !INVOICE_ID.matcher(paymentId).matches()) {
            throw new PayzumValidationException(
                    "paymentID", "must look like \"pzi_\" followed by 24-32 lowercase alphanumerics");
        }

        final PayzumClient.RequestOptions options = new PayzumClient.RequestOptions();
        options.method = "GET";
        options.path = "/v1/invoices/" + paymentId + "/status";
        options.authenticated = false;

        final Map<String, Object> document = client.send(options);

        final String wireStatus = PayzumClient.stringField(document, "status");
        final PaymentStatus status = PaymentStatus.fromBuyer(wireStatus);

        final String id = PayzumClient.stringField(document, "id");

        return new BuyerInvoice(id == null || id.isEmpty() ? paymentId : id, status, document);
    }
}
