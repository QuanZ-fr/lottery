package com.lottery.application.worker;

import com.lottery.domain.activity.service.partake.IActivityPartake;
import com.lottery.domain.strategy.repository.IDrawReservationRepository;
import com.lottery.domain.strategy.repository.IDrawReservationRepository.Outcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DrawReservationRecovery {

    private static final Logger logger = LoggerFactory.getLogger(DrawReservationRecovery.class);

    private final IDrawReservationRepository reservations;
    private final IActivityPartake activityPartake;

    public DrawReservationRecovery(IDrawReservationRepository reservations, IActivityPartake activityPartake) {
        this.reservations = reservations;
        this.activityPartake = activityPartake;
    }

    @Scheduled(fixedDelayString = "${lottery.reservation.recovery-delay-ms:60000}",
            initialDelayString = "${lottery.reservation.recovery-delay-ms:60000}")
    @SchedulerLock(name = "drawReservationRecovery", lockAtMostFor = "PT10M")
    public void recoverExpiredReservations() {
        for (Long reservationId : reservations.expiredReservationIds()) {
            try {
                reservations.releaseIfExpired(reservationId, reservation ->
                        activityPartake.hasRecordedDraw(reservation.getUserId(), reservation.getTakeId())
                                ? Outcome.CONFIRMED : Outcome.RELEASED);
            } catch (RuntimeException failure) {
                logger.error("Cannot reconcile draw reservation {}", reservationId, failure);
            }
        }
    }
}
