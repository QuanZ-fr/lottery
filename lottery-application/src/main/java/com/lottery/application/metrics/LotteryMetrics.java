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
 *   <li>{@code lottery_prizes_delivered_total{type}}
 *   <li>{@code lottery_invoices_republished_total}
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

    public void invoicesRepublished(int count) {
        registry.counter("lottery.invoices.republished").increment(count);
    }
}
