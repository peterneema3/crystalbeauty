package ie.crystalbeauty.crystalbeauty.payment;

import ie.crystalbeauty.crystalbeauty.appointment.Appointment;
import ie.crystalbeauty.crystalbeauty.appointment.AppointmentRepository;
import ie.crystalbeauty.crystalbeauty.appointment.AppointmentStatus;
import ie.crystalbeauty.crystalbeauty.professional.ProfessionalRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

@Service
public class AppointmentPaymentService {
    private final AppointmentRepository appointments;
    private final ProfessionalRepository professionals;
    private final Clock clock;
    private final boolean demoEnabled;

    public AppointmentPaymentService(AppointmentRepository appointments,
                                     ProfessionalRepository professionals, Clock clock,
                                     @Value("${payments.demo.enabled:false}") boolean demoEnabled) {
        this.appointments = appointments;
        this.professionals = professionals;
        this.clock = clock;
        this.demoEnabled = demoEnabled;
    }

    @Transactional
    public String startCheckout(Long id, String email) {
        requireDemo();
        Appointment a = owned(id, email, true);
        requireSavedPrice(a);
        requireDemoReference(a);
        if (!canPay(a)) {
            throw new IllegalArgumentException("This reservation is unavailable for payment. Please make a new reservation.");
        }
        if (a.getCheckoutSessionId() == null) {
            a.setCheckoutSessionId("demo_checkout_" + UUID.randomUUID());
        }
        String path = "/appointments/" + a.getId() + "/deposit/demo";
        a.setCheckoutUrl(path);
        return path;
    }

    @Transactional(readOnly = true)
    public Appointment getDemoCheckout(Long id, String email) {
        requireDemo();
        Appointment a = owned(id, email, false);
        requireSavedPrice(a);
        requireStartedDemo(a);
        return a;
    }

    public boolean canPay(Appointment a) {
        Instant now = clock.instant();
        return a.getStatus() == AppointmentStatus.PENDING_PAYMENT
                && a.getDepositStatus() == DepositStatus.UNPAID
                && a.getHoldExpiresAt() != null && a.getHoldExpiresAt().isAfter(now)
                && a.getStartTime().isAfter(now);
    }

    @Transactional
    public String completeDemoPayment(Long id, String email, DemoPaymentOutcome outcome) {
        requireDemo();
        Appointment a = owned(id, email, true);
        requireSavedPrice(a);
        requireStartedDemo(a);
        if (outcome == null) throw new IllegalArgumentException("Choose a demo payment outcome.");
        if (a.getDepositStatus() == DepositStatus.PAID) {
            return "The demo deposit is already recorded. No additional payment was made.";
        }
        if (a.getStatus() != AppointmentStatus.PENDING_PAYMENT
                || a.getDepositStatus() != DepositStatus.UNPAID) {
            throw new IllegalArgumentException("This reservation is no longer awaiting a deposit.");
        }
        // Use the same professional lock as booking, then recheck the deadline.
        professionals.findForBooking(a.getProfessional().getId())
                .orElseThrow(() -> new IllegalArgumentException("This professional is unavailable."));
        if (!canPay(a)) {
            a.setStatus(AppointmentStatus.EXPIRED);
            return "The reservation expired. No demo payment was recorded. Please make a new reservation.";
        }
        if (outcome == DemoPaymentOutcome.DECLINED) {
            return "Demo payment declined. No money was charged. You can try again before the reservation deadline.";
        }
        if (outcome == DemoPaymentOutcome.CANCELLED) {
            return "Demo checkout closed. No money was charged. Your reservation remains held until its original deadline.";
        }
        // Simulation only: this prefix distinguishes the reference from a real payment.
        a.setPaymentIntentId("demo_payment_" + UUID.randomUUID());
        a.setDepositPaidAt(clock.instant());
        a.setDepositStatus(DepositStatus.PAID);
        a.setStatus(AppointmentStatus.CONFIRMED);
        a.setHoldExpiresAt(null);
        return "Demo payment successful. Your appointment is confirmed. No real money was charged.";
    }

    @Transactional
    public void checkCustomerPayment(Long id, String email) {
        expireIfNeeded(owned(id, email, true));
    }

    @Transactional
    public void expireReservation(Long id) {
        appointments.findForPayment(id).ifPresent(this::expireIfNeeded);
    }

    private void expireIfNeeded(Appointment a) {
        if (a.getStatus() == AppointmentStatus.PENDING_PAYMENT && a.getDepositStatus() != DepositStatus.PAID
                && ((a.getHoldExpiresAt() != null && !a.getHoldExpiresAt().isAfter(clock.instant()))
                || !a.getStartTime().isAfter(clock.instant()))) {
            a.setStatus(AppointmentStatus.EXPIRED);
        }
    }

    private Appointment owned(Long id, String email, boolean lock) {
        Appointment a = (lock ? appointments.findForPayment(id) : appointments.findById(id))
                .orElseThrow(this::notFound);
        if (a.getCustomerAccount() == null
                || !a.getCustomerAccount().getEmail().equalsIgnoreCase(email)) throw notFound();
        return a;
    }

    private void requireDemo() {
        if (!demoEnabled) {
            throw new IllegalArgumentException("Demo checkout is disabled. Set payments.demo.enabled=true for the school demonstration.");
        }
    }

    private void requireSavedPrice(Appointment a) {
        if (a.getBookedPrice() == null || a.getDepositAmount() == null
                || a.getBookedPrice().signum() <= 0 || a.getDepositAmount().signum() <= 0
                || a.getDepositAmount().compareTo(a.getBookedPrice()) > 0) {
            throw new IllegalArgumentException("This older reservation has no valid saved price. Please make a new reservation.");
        }
    }

    private void requireDemoReference(Appointment a) {
        if (a.getCheckoutSessionId() != null && !a.getCheckoutSessionId().startsWith("demo_checkout_")) {
            throw new IllegalArgumentException("This reservation used an external checkout. Please make a new reservation for the demo.");
        }
    }

    private void requireStartedDemo(Appointment a) {
        requireDemoReference(a);
        if (a.getCheckoutSessionId() == null) {
            throw new IllegalArgumentException("Open demo checkout using Pay deposit in My appointments first.");
        }
    }

    private ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Reservation not found");
    }
}