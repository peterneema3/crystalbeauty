package ie.crystalbeauty.crystalbeauty.appointment;

import ie.crystalbeauty.crystalbeauty.payment.DepositStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Service
public class AppointmentCancellationService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final AppointmentRepository appointments;
    private final Clock clock;
    private final boolean demoEnabled;

    public AppointmentCancellationService(
            AppointmentRepository appointments,
            Clock clock,
            @Value("${payments.demo.enabled:false}") boolean demoEnabled) {

        this.appointments = appointments;
        this.clock = clock;
        this.demoEnabled = demoEnabled;
    }

    @Transactional(readOnly = true)
    public CancellationPreview preview(Long id, String email) {
        Appointment a = owned(id, email, false);

        return a.getStatus() == AppointmentStatus.CANCELLED
                ? recorded(a)
                : quote(a, clock.instant());
    }

    @Transactional
    public CancellationPreview cancel(
            Long id,
            String email,
            BigDecimal expectedRefundAmount,
            DepositStatus expectedDepositStatus) {

        // The row lock also serializes this request with demo payment and expiry.
        Appointment a = owned(id, email, true);

        if (a.getStatus() == AppointmentStatus.CANCELLED) {
            return recorded(a);
        }

        Instant now = clock.instant();
        CancellationPreview current = quote(a, now);

        // These values acknowledge the preview.
        // They never decide the actual refund.
        if (expectedRefundAmount == null
                || expectedDepositStatus == null
                || current.refundAmount().compareTo(expectedRefundAmount) != 0
                || a.getDepositStatus() != expectedDepositStatus) {

            throw new IllegalArgumentException(
                    "The payment or refund outcome has changed. "
                            + "Please review the updated cancellation before confirming.");
        }

        a.setRefundAmount(current.refundAmount());
        a.setCancelledAt(now);
        a.setStatus(AppointmentStatus.CANCELLED);
        a.setHoldExpiresAt(null);

        if (current.refundAmount().signum() > 0) {
            a.setDepositStatus(DepositStatus.REFUNDED);
            a.setRefundId("demo_refund_" + UUID.randomUUID());
        }

        return recorded(a);
    }

    private CancellationPreview quote(Appointment a, Instant now) {
        if (a.hasReceptionPaymentData()) {
            throw new IllegalArgumentException("A reception payment is already recorded. Please contact reception to review this appointment.");
        }
        if (!a.getStartTime().isAfter(now)) {
            throw new IllegalArgumentException(
                    "Appointments that have started cannot be cancelled online.");
        }

        if (a.getCheckoutSessionId() != null
                && !a.getCheckoutSessionId().startsWith("demo_checkout_")) {

            throw new IllegalArgumentException(
                    "This appointment used an external checkout. "
                            + "Please contact reception.");
        }

        if (a.getStatus() == AppointmentStatus.PENDING_PAYMENT
                && a.getDepositStatus() == DepositStatus.UNPAID) {

            if (a.getHoldExpiresAt() == null
                    || !a.getHoldExpiresAt().isAfter(now)
                    || a.getPaymentIntentId() != null
                    || a.getRefundId() != null) {

                throw new IllegalArgumentException(
                        "This reservation is no longer available for online cancellation. "
                                + "Refresh My appointments or contact reception.");
            }

            return new CancellationPreview(
                    a,
                    ZERO,
                    "No deposit has been paid. "
                            + "Cancelling releases the reserved time. No refund is due.",
                    false);
        }

        if (a.getStatus() != AppointmentStatus.CONFIRMED
                || a.getDepositStatus() != DepositStatus.PAID) {

            throw new IllegalArgumentException(
                    "This appointment cannot be cancelled online. "
                            + "Please contact reception if you need help.");
        }

        if (!demoEnabled
                || a.getPaymentIntentId() == null
                || !a.getPaymentIntentId().startsWith("demo_payment_")
                || a.getDepositAmount() == null
                || a.getDepositAmount().signum() <= 0
                || a.getRefundId() != null) {

            throw new IllegalArgumentException(
                    "A valid demo payment is required for simulated refunds. "
                            + "Please contact reception to review this record.");
        }

        // Exactly 48 elapsed hours qualifies for a full refund.
        // Dublin clock changes do not alter this calculation.
        boolean eligible = !a.getStartTime()
                .isBefore(now.plus(Duration.ofHours(48)));

        if (eligible) {
            return new CancellationPreview(
                    a,
                    a.getDepositAmount(),
                    "You are cancelling at least 48 hours before the appointment. "
                            + "Your full demo deposit will be refunded.",
                    false);
        }

        return new CancellationPreview(
                a,
                ZERO,
                "You are cancelling less than 48 hours before the appointment. "
                        + "Your demo deposit will be retained. "
                        + "No further balance will be due.",
                false);
    }

    private CancellationPreview recorded(Appointment a) {
        String message;

        if (a.getCancelledAt() == null || a.getRefundAmount() == null) {
            message = "This appointment is already cancelled. "
                    + "Contact reception if you need to check its historical payment record.";

        } else if (a.getRefundAmount().signum() > 0) {
            message = "Appointment cancelled. A demo deposit refund of €"
                    + a.getRefundAmount().toPlainString()
                    + " is recorded. No real money was transferred.";

        } else if (a.getDepositStatus() == DepositStatus.PAID) {
            message = "Appointment cancelled. "
                    + "The demo deposit was retained under the 48-hour cancellation policy. "
                    + "No further balance is due.";

        } else {
            message = "Reservation cancelled. "
                    + "No deposit was paid and no refund is due.";
        }

        return new CancellationPreview(
                a,
                a.getRefundAmount(),
                message,
                true);
    }

    private Appointment owned(Long id, String email, boolean lock) {
        Appointment a = (
                lock
                        ? appointments.findForPayment(id)
                        : appointments.findById(id)
        ).orElseThrow(this::notFound);

        if (a.getCustomerAccount() == null
                || !a.getCustomerAccount().getEmail().equalsIgnoreCase(email)) {

            throw notFound();
        }

        return a;
    }

    private ResponseStatusException notFound() {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Appointment not found");
    }

    public record CancellationPreview(
            Appointment appointment,
            BigDecimal refundAmount,
            String explanation,
            boolean alreadyCancelled) {
    }
}