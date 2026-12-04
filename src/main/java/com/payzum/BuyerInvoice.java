package com.payzum;

import java.util.Collections;
import java.util.Map;

/**
 * The buyer-surface view of an invoice.
 *
 * <p>The buyer surface is camelCase on the wire, unlike the merchant surface, and
 * its amounts are decimal strings — which is the whole reason to read it.
 */
public final class BuyerInvoice {

    private final String id;

    private final PaymentStatus status;

    private final Map<String, Object> raw;

    BuyerInvoice(final String id, final PaymentStatus status, final Map<String, Object> raw) {
        this.id = id;
        this.status = status;
        this.raw = Collections.unmodifiableMap(raw);
    }

    /**
     * The payment id.
     *
     * @return the id
     */
    public String id() {
        return id;
    }

    /**
     * The canonical status.
     *
     * @return the status
     */
    public PaymentStatus status() {
        return status;
    }

    /**
     * The deposit address.
     *
     * @return the address
     */
    public String payAddress() {
        return PayzumClient.stringField(raw, "payAddress");
    }

    /**
     * The amount to pay, as an exact decimal string.
     *
     * @return the amount
     */
    public String payAmount() {
        return PayzumClient.stringField(raw, "payAmount");
    }

    /**
     * The asset to pay.
     *
     * @return the asset
     */
    public String payCurrency() {
        return PayzumClient.stringField(raw, "payCurrency");
    }

    /**
     * The price, as an exact decimal string.
     *
     * @return the amount
     */
    public String priceAmount() {
        return PayzumClient.stringField(raw, "priceAmount");
    }

    /**
     * The price currency.
     *
     * @return the currency
     */
    public String priceCurrency() {
        return PayzumClient.stringField(raw, "priceCurrency");
    }

    /**
     * What has arrived, as an exact decimal string.
     *
     * @return the amount
     */
    public String amountReceived() {
        return PayzumClient.stringField(raw, "amountReceived");
    }

    /**
     * What is still owed, as an exact decimal string.
     *
     * @return the amount
     */
    public String amountRemaining() {
        return PayzumClient.stringField(raw, "amountRemaining");
    }

    /**
     * When the invoice expires, ISO 8601.
     *
     * @return the timestamp
     */
    public String expiresAt() {
        return PayzumClient.stringField(raw, "expiresAt");
    }

    /**
     * When it was paid, ISO 8601.
     *
     * @return the timestamp
     */
    public String paidAt() {
        return PayzumClient.stringField(raw, "paidAt");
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
