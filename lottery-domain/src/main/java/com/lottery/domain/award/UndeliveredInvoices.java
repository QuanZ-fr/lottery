package com.lottery.domain.award;

import java.util.List;

/**
 * Orders published long ago and still not delivered.
 *
 * @param toResend orders to publish again
 * @param held orders that used up their resends and now wait for an operator
 */
public record UndeliveredInvoices(List<Invoice> toResend, List<Invoice> held) {

    public UndeliveredInvoices {
        toResend = List.copyOf(toResend);
        held = List.copyOf(held);
    }
}
