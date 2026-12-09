package com.lottery.application.jobs;

import com.lottery.domain.award.OrderRepository;
import com.lottery.domain.strategy.DrawReservationRepository;
import com.lottery.domain.strategy.DrawReservationRepository.Outcome;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Settles reservations left pending by a crash between the main database commit and the shard commit: keeps
 * them if the order exists in the user's shard, otherwise gives the award stock back.
 */
@Component
public class DrawReservationRecoveryJob {

    private static final Logger log = LoggerFactory.getLogger(DrawReservationRecoveryJob.class);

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
        for (long reservationId : reservations.expiredReservationIds()) {
            try {
                Outcome outcome = reservations.releaseIfExpired(
                        reservationId,
                        reservation -> orders.hasRecordedDraw(reservation.userId(), reservation.takeId())
                                ? Outcome.CONFIRMED
                                : Outcome.RELEASED);
                log.info("Expired reservation {} settled: {}", reservationId, outcome);
            } catch (RuntimeException failure) {
                // Rolled back; the next run tries again.
                log.error("Cannot settle draw reservation {}", reservationId, failure);
            }
        }
    }
}
