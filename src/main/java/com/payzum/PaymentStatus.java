package com.payzum;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * One canonical payment status, mapped from the two vocabularies the API uses.
 *
 * <p>The merchant surface emits five values and the buyer surface emits six, with
 * no name in common. Without one mapping every integrator invents their own, and
 * the interesting cases are exactly where they get it wrong.
 */
public enum PaymentStatus {

    /** The invoice exists and nothing has arrived yet. */
    WAITING("waiting"),

    /** Some of the amount arrived. Not paid in full. */
    PARTIALLY_PAID("partially_paid"),

    /** Paid in full. The only state safe to fulfil. */
    FINISHED("finished"),

    /** The invoice expired before it was paid. */
    EXPIRED("expired"),

    /** The payment failed. */
    FAILED("failed");

    private static final List<PaymentStatus> ALL = Collections.unmodifiableList(Arrays.asList(values()));

    private final String wire;

    PaymentStatus(final String wire) {
        this.wire = wire;
    }

    /**
     * The value the merchant surface uses.
     *
     * @return the wire value
     */
    public String wire() {
        return wire;
    }

    /** The five canonical statuses. */
    public static List<PaymentStatus> all() {
        return ALL;
    }

    /**
     * Map {@code payment_status} from the merchant surface.
     *
     * <p>Only these five ever appear. {@code unconfirmed} does not exist — older
     * docs listed it. {@code overpaid} arrives as {@link #FINISHED} and
     * {@code cancelled} as {@link #FAILED}.
     *
     * @param value the wire value
     * @return the canonical status
     * @throws PayzumUnknownStatusException when the value is not one of the five
     */
    public static PaymentStatus fromMerchant(final String value) {
        for (final PaymentStatus status : ALL) {
            if (status.wire.equals(value)) {
                return status;
            }
        }

        throw new PayzumUnknownStatusException("merchant", value);
    }

    /**
     * Map {@code status} from the buyer surface ({@code GET /v1/invoices/{id}/status}).
     *
     * <p>{@code overpaid} collapses to {@link #FINISHED} and {@code cancelled} to
     * {@link #FAILED}, so both surfaces produce the same canonical value for the
     * same invoice.
     *
     * @param value the wire value
     * @return the canonical status
     * @throws PayzumUnknownStatusException when the value is not one of the six
     */
    public static PaymentStatus fromBuyer(final String value) {
        if (value == null) {
            throw new PayzumUnknownStatusException("buyer", null);
        }

        switch (value) {
            case "pending":
                return WAITING;
            case "partial":
                return PARTIALLY_PAID;
            case "paid":
            case "overpaid":
                return FINISHED;
            case "expired":
                return EXPIRED;
            case "cancelled":
                return FAILED;
            default:
                throw new PayzumUnknownStatusException("buyer", value);
        }
    }

    /**
     * No further transitions happen from here.
     *
     * @return true for finished, expired and failed
     */
    public boolean isTerminal() {
        return this == FINISHED || this == EXPIRED || this == FAILED;
    }

    /**
     * The invoice was paid in full and is safe to fulfil.
     *
     * @return true only for finished
     */
    public boolean isPaid() {
        return this == FINISHED;
    }
}
