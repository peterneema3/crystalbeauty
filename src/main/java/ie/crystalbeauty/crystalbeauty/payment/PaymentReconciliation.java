package ie.crystalbeauty.crystalbeauty.payment;

import ie.crystalbeauty.crystalbeauty.appointment.AppointmentRepository;
import ie.crystalbeauty.crystalbeauty.appointment.AppointmentStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import java.time.Clock;
import java.util.List;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "payments.reconciliation.enabled", havingValue = "true", matchIfMissing = true)
public class PaymentReconciliation {
    private static final Logger log = LoggerFactory.getLogger(PaymentReconciliation.class);
    private final AppointmentRepository appointments;
    private final AppointmentPaymentService payments;
    private final Clock clock;

    public PaymentReconciliation(AppointmentRepository appointments, AppointmentPaymentService payments, Clock clock) {
        this.appointments = appointments;
        this.payments = payments;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${payments.reconciliation-delay-ms:30000}")
    public void reconcileExpiredReservations() {
        long afterId = 0;
        List<Long> ids;
        do {
            ids = appointments.findExpiredReservationIds(afterId, clock.instant(),
                    AppointmentStatus.PENDING_PAYMENT, PageRequest.of(0, 100));
            for (Long id : ids) {
                try { payments.expireReservation(id); }
                catch (RuntimeException e) {
                    log.warn("Reservation expiry will retry appointment {} ({})", id, e.getClass().getSimpleName());
                }
                afterId = id;
            }
        } while (ids.size() == 100);
    }
}