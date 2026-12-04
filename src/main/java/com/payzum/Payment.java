package com.payzum;

import java.util.Collections;
import java.util.Map;

/**
 * An invoice on the merchant surface.
 *
 * <p>Monetary fields are decimal <b>strings</b>, exactly as the server sent them.
 * {@link #raw()} keeps every field the API returned, so a new one never breaks a
 * caller.
 */
public final class Payment {

    private final Map<String, Object> raw;

    Payment(final Map<String, Object> raw) {
        this.raw = Collections.unmodifiableMap(raw);
    }

    /**
     * The Payzum payment id. Final once created.
     *
     * @return the id
     */
    public String paymentId() {
        return PayzumClient.stringField(raw, "payment_id");
    }

    /**
     * The raw {@code payment_status} the API sent.
     *
     * @return the wire value
     */
    public String wireStatus() {
        return PayzumClient.stringField(raw, "payment_status");
    }

    /**
     * The canonical status, or null when the API sent a value this version does
     * not know.
     *
     * <p>A value this SDK does not recognise is not guessed at: treating a new
     * status as paid would fulfil an unpaid order.
     *
     * @return the status, or null
     */
    public PaymentStatus status() {
        final String wire = wireStatus();

        if (wire == null) {
            return null;
        }

        try {
            return PaymentStatus.fromMerchant(wire);
        } catch (final PayzumUnknownStatusException exception) {
            return null;
        }
    }

    /**
     * The single-use deposit address, or null on an unresolved draft.
     *
     * @return the address
     */
    public String payAddress() {
        return PayzumClient.stringField(raw, "pay_address");
    }

    /**
     * The price, as an exact decimal string.
     *
     * @return the amount
     */
    public String priceAmount() {
        return PayzumClient.stringField(raw, "price_amount");
    }

    /**
     * The price currency.
     *
     * @return the currency
     */
    public String priceCurrency() {
        return PayzumClient.stringField(raw, "price_currency");
    }

    /**
     * The amount to pay, or null on an unresolved draft.
     *
     * @return the amount
     */
    public String payAmount() {
        return PayzumClient.stringField(raw, "pay_amount");
    }

    /**
     * The asset to pay, or null on an unresolved draft.
     *
     * @return the asset
     */
    public String payCurrency() {
        return PayzumClient.stringField(raw, "pay_currency");
    }

    /**
     * What has actually arrived, as an exact decimal string.
     *
     * @return the amount
     */
    public String actuallyPaid() {
        return PayzumClient.stringField(raw, "actually_paid");
    }

    /**
     * Alias of {@link #actuallyPaid()}.
     *
     * @return the amount
     */
    public String amountReceived() {
        return PayzumClient.stringField(raw, "amount_received");
    }

    /**
     * Your own reference, echoed verbatim.
     *
     * @return the reference
     */
    public String orderId() {
        return PayzumClient.stringField(raw, "order_id");
    }

    /**
     * The hosted checkout URL, or null when none is configured.
     *
     * @return the URL
     */
    public String invoiceUrl() {
        return PayzumClient.stringField(raw, "invoice_url");
    }

    /**
     * The chain, when the invoice resolved to one.
     *
     * @return the network
     */
    public String network() {
        return PayzumClient.stringField(raw, "network");
    }

    /**
     * Every field the API returned.
     *
     * @return the raw document
     */
    public Map<String, Object> raw() {
        return raw;
    }
}
