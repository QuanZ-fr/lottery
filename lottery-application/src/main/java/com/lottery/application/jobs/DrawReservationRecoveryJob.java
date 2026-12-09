package com.lottery.application.jobs;

import com.lottery.domain.award.OrderRepository;
import com.lottery.domain.strategy.DrawReservationRepository;
import com.lottery.domain.strategy.DrawReservationRepository.Outcome;
import java.util.List;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Settles reservations left pending by a crash between the main database commit and the shard commit: keeps
 * them if the order exists in the user's shard, otherwise gives the award stock back.
 *
 * <p>Pages through the expired reservations by id, so reservations that keep failing (logged, retried on the
 * next run) never block the ones after them.
 */
@Component
public class DrawReservationRecoveryJob {

    private static final Logger log = LoggerFactory.getLogger(DrawReservationRecoveryJob.class);
    static final int PAGE_SIZE = 100;

    private final DrawReservationRepository reservations;
    private final OrderRepository orders;

    public DrawReservationRecoveryJob(DrawReservationRepository reservations, OrderRepository orders) {
        this.reservations = reservations;
        this.orders = orders;
    }

    @Scheduled(
            fixedDelayString = "${lottery.reservation.recovery-delay:PT1M}",
            initialDelayString = "${lottery.reservation.recovery-delay:PT1M}")
    @SchedulerLock(name = "drawReservationRecovery", lockAtMostFor = "PT10M")
    public void recoverExpiredReservations() {
        int failed = 0;
        List<Long> page = reservations.expiredReservationIds(0, PAGE_SIZE);
        while (!page.isEmpty()) {
            for (long reservationId : page) {
                if (!recover(reservationId)) {
                    failed++;
                }
            }
            page = reservations.expiredReservationIds(page.getLast(), PAGE_SIZE);
        }
        if (failed > 0) {
            log.warn("{} expired reservations could not be settled; retrying on the next run", failed);
        }
    }

    private boolean recover(long reservationId) {
        try {
            Outcome outcome = reservations.releaseIfExpired(
                    reservationId,
                    reservation -> orders.hasRecordedDraw(reservation.userId(), reservation.takeId())
                            ? Outcome.CONFIRMED
                            : Outcome.RELEASED);
            log.info("Expired reservation {} settled: {}", reservationId, outcome);
            return true;
        } catch (RuntimeException failure) {
            // Rolled back; the next run tries again.
            log.error("Cannot settle draw reservation {}", reservationId, failure);
            return false;
        }
    }
}
