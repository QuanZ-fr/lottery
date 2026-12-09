package com.lottery.application.metrics;

import com.lottery.application.draw.DrawOutcome;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.shared.LotteryException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * Business metrics, exported on {@code /actuator/prometheus}:
 *
 * <ul>
 *   <li>{@code lottery_draws_total{outcome=won|lost|rejected, reason}} and {@code lottery_draw_seconds}
 *   <li>{@code lottery_prizes_delivered_total{type}}: deliveries confirmed by a committed transaction
 *   <li>{@code lottery_invoices_sent_total{result=published|failed}}: Kafka acknowledgements of invoice sends
 *   <li>{@code lottery_invoices_retried_total{reason=unpublished|undelivered}}: sends started by the retry job
 *   <li>{@code lottery_stock_units_settled_total{result=confirmed|given_back}}: units found in flight by
 *       reconciliation
 * </ul>
 */
@Component
public class LotteryMetrics {

    private final MeterRegistry registry;
    private final Timer drawTimer;

    public LotteryMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.drawTimer = Timer.builder("lottery.draw")
                .description("Time to run one draw")
                .publishPercentileHistogram()
                .register(registry);
    }

    public DrawOutcome recordDraw(Supplier<DrawOutcome> draw) {
        Timer.Sample sample = Timer.start(registry);
        try {
            DrawOutcome outcome = draw.get();
            String result = outcome instanceof DrawOutcome.Won ? "won" : "lost";
            registry.counter("lottery.draws", "outcome", result, "reason", "none")
                    .increment();
            return outcome;
        } catch (LotteryException e) {
            registry.counter(
                            "lottery.draws",
                            "outcome",
                            "rejected",
                            "reason",
                            e.code().name())
                    .increment();
            throw e;
        } finally {
            sample.stop(drawTimer);
        }
    }

    public void prizeDelivered(AwardType type) {
        registry.counter("lottery.prizes.delivered", "type", type.name()).increment();
    }

    public void invoiceSent(boolean published) {
        registry.counter("lottery.invoices.sent", "result", published ? "published" : "failed")
                .increment();
    }

    public void invoicesRetried(String reason, int count) {
        registry.counter("lottery.invoices.retried", "reason", reason).increment(count);
    }

    /** Orders that automatic delivery gave up on; each one needs an operator. Alert when this grows. */
    public void invoicesHeld(int count) {
        registry.counter("lottery.invoices.held").increment(count);
    }

    /** A stale stock counter was found and dropped: Redis lost acknowledged writes. Alert on any. */
    public void stockCounterDiscarded() {
        registry.counter("lottery.stock.counter.discarded").increment();
    }

    public void stockUnitsSettled(int confirmed, int givenBack) {
        registry.counter("lottery.stock.units.settled", "result", "confirmed").increment(confirmed);
        registry.counter("lottery.stock.units.settled", "result", "given_back").increment(givenBack);
    }
}
