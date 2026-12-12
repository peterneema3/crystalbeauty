package ie.crystalbeauty.crystalbeauty.payment;

import ie.crystalbeauty.crystalbeauty.account.*;
import ie.crystalbeauty.crystalbeauty.appointment.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
public class ReceptionPaymentService {
    private final AppointmentRepository appointments;
    private final CustomerAccountRepository accounts;
    private final Clock clock;
    private final boolean demoEnabled;

    public ReceptionPaymentService(AppointmentRepository appointments, CustomerAccountRepository accounts,
                                   Clock clock, @Value("${payments.demo.enabled:false}") boolean demoEnabled) {
        this.appointments = appointments;
        this.accounts = accounts;
        this.clock = clock;
        this.demoEnabled = demoEnabled;
    }

    @Transactional
    public String record(Long id, String staffEmail, ReceptionPaymentMethod method, BigDecimal expectedAmount) {
        requireDemo();
        CustomerAccount staff = requireStaff(staffEmail);
        // All deposit, cancellation, reception and completion writes share this row lock.
        Appointment a = locked(id);
        if (a.getStatus() != AppointmentStatus.CONFIRMED && a.getStatus() != AppointmentStatus.COMPLETED) {
            throw new IllegalArgumentException("Only confirmed appointments can be settled at reception.");
        }
        BigDecimal due = requireReady(a, clock.instant());
        if (a.hasReceptionPaymentData()) {
            requireCompleteReceipt(a, due);
            return "The demo reception payment is already recorded. No additional payment was made.";
        }
        if (a.getStatus() == AppointmentStatus.COMPLETED) {
            throw new IllegalArgumentException("This completed appointment cannot receive a new reception payment.");
        }
        if (due.signum() == 0) throw new IllegalArgumentException("There is no remaining balance to record.");
        if (method == null || expectedAmount == null || expectedAmount.compareTo(due) != 0) {
            throw new IllegalArgumentException("The payment details do not match the saved balance. Review this page before trying again.");
        }
        a.setReceptionAmount(due);
        a.setReceptionPaymentMethod(method);
        a.setReceptionPaymentReference("demo_reception_" + UUID.randomUUID());
        a.setReceptionPaidAt(clock.instant());
        a.setReceptionPaidBy(staff);
        return "Demo reception payment recorded. The appointment is paid in full. No real money was transferred.";
    }

    @Transactional
    public String complete(Long id, String staffEmail) {
        requireDemo();
        CustomerAccount staff = requireStaff(staffEmail);
        Appointment a = locked(id);
        if (a.getStatus() == AppointmentStatus.COMPLETED) {
            return "This appointment is already completed. Its original history has been kept.";
        }
        if (a.getStatus() != AppointmentStatus.CONFIRMED) {
            throw new IllegalArgumentException("Only confirmed appointments can be marked completed.");
        }
        Instant now = clock.instant();
        BigDecimal due = requireReady(a, now);
        if (a.hasReceptionPaymentData()) requireCompleteReceipt(a, due);
        if (a.getRemainingBalance().signum() != 0) {
            throw new IllegalArgumentException("Record the remaining demo payment before marking this appointment completed.");
        }
        a.setStatus(AppointmentStatus.COMPLETED);
        a.setCompletedAt(now);
        a.setCompletedBy(staff);
        return "Appointment completed. Its saved payment and completion history are available below.";
    }

    public ReceptionState assess(Appointment a) {
        if (a.getStatus() == AppointmentStatus.COMPLETED) {
            return new ReceptionState(false, false, "This appointment is completed.");
        }
        if (a.getStatus() != AppointmentStatus.CONFIRMED) {
            return new ReceptionState(false, false, "Only confirmed appointments can be settled at reception.");
        }
        try {
            requireDemo();
            BigDecimal due = requireReady(a, clock.instant());
            if (a.hasReceptionPaymentData()) {
                requireCompleteReceipt(a, due);
                return new ReceptionState(false, true, "Payment is recorded. You can now confirm that the treatment is completed.");
            }
            if (due.signum() == 0) {
                return new ReceptionState(false, true, "The saved deposit covers the full price. No reception payment is needed.");
            }
            return new ReceptionState(true, false, "Record the remaining demo payment, then confirm treatment completion.");
        } catch (IllegalArgumentException e) {
            return new ReceptionState(false, false, e.getMessage());
        }
    }

    private BigDecimal requireReady(Appointment a, Instant now) {
        if (a.getDepositStatus() != DepositStatus.PAID || a.getBookedPrice() == null
                || a.getDepositAmount() == null || a.getBookedPrice().signum() <= 0
                || a.getDepositAmount().signum() <= 0 || a.getDepositAmount().compareTo(a.getBookedPrice()) > 0) {
            throw new IllegalArgumentException("A paid deposit and valid saved price are required. Older records may need separate review.");
        }
        if (a.getPaymentIntentId() == null || !a.getPaymentIntentId().startsWith("demo_payment_")
                || (a.getCheckoutSessionId() != null && !a.getCheckoutSessionId().startsWith("demo_checkout_"))) {
            throw new IllegalArgumentException("A demo deposit is required for simulated reception payments.");
        }
        if (a.getStartTime() == null || a.getEndTime() == null || !a.getEndTime().isAfter(a.getStartTime())) {
            throw new IllegalArgumentException("Check the appointment times before recording payment.");
        }
        if (a.getEndTime().isAfter(now)) {
            throw new IllegalArgumentException("Reception payment and completion are available after the scheduled end time.");
        }
        return a.getBookedPrice().subtract(a.getDepositAmount());
    }

    private void requireCompleteReceipt(Appointment a, BigDecimal due) {
        if (a.getReceptionAmount() == null || due.signum() <= 0 || a.getReceptionAmount().compareTo(due) != 0
                || a.getReceptionPaymentMethod() == null || a.getReceptionPaidAt() == null
                || a.getReceptionPaidBy() == null || a.getReceptionPaymentReference() == null
                || !a.getReceptionPaymentReference().startsWith("demo_reception_")) {
            throw new IllegalArgumentException("The saved reception payment needs review. No new payment has been recorded.");
        }
    }

    private CustomerAccount requireStaff(String email) {
        if (email == null) throw forbidden();
        CustomerAccount staff = accounts.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(this::forbidden);
        if (!staff.isEnabled() || (staff.getRole() != AccountRole.STAFF && staff.getRole() != AccountRole.ADMIN)) {
            throw forbidden();
        }
        return staff;
    }

    private Appointment locked(Long id) {
        return appointments.findForPayment(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Appointment not found"));
    }

    private void requireDemo() {
        if (!demoEnabled) throw new IllegalArgumentException("Simulated reception payments are disabled.");
    }

    private ResponseStatusException forbidden() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "An enabled staff or administrator account is required");
    }

    public record ReceptionState(boolean canRecord, boolean canComplete, String explanation) { }
}