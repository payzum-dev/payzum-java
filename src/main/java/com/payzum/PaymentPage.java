package com.payzum;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * One page of invoices.
 *
 * <p>Pagination is {@code page} (zero-based) plus {@code limit}, not an offset.
 * Drafts created with {@code pay_currency: "all"} that nobody resolved are not
 * listed; fetch those by id.
 */
public final class PaymentPage {

    private final List<Payment> items;

    private final int limit;

    private final int page;

    private final int pagesCount;

    private final int total;

    PaymentPage(final Map<String, Object> raw) {
        final List<Payment> collected = new ArrayList<>();
        final Object rows = PayzumClient.field(raw, "data");

        if (rows instanceof List) {
            for (final Object row : (List<?>) rows) {
                if (row instanceof Map) {
                    @SuppressWarnings("unchecked")
                    final Map<String, Object> entry = (Map<String, Object>) row;
                    collected.add(new Payment(entry));
                }
            }
        }

        this.items = Collections.unmodifiableList(collected);
        this.limit = PayzumClient.intField(raw, "limit");
        this.page = PayzumClient.intField(raw, "page");
        this.pagesCount = PayzumClient.intField(raw, "pagesCount");
        this.total = PayzumClient.intField(raw, "total");
    }

    /**
     * The invoices on this page.
     *
     * @return the items
     */
    public List<Payment> items() {
        return items;
    }

    /**
     * The page size that was applied.
     *
     * @return the limit
     */
    public int limit() {
        return limit;
    }

    /**
     * The zero-based page index.
     *
     * @return the page
     */
    public int page() {
        return page;
    }

    /**
     * How many pages exist in total.
     *
     * @return the count
     */
    public int pagesCount() {
        return pagesCount;
    }

    /**
     * How many invoices exist in total.
     *
     * @return the total
     */
    public int total() {
        return total;
    }
}
