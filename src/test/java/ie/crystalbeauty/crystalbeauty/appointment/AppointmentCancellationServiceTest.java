package ie.crystalbeauty.crystalbeauty.appointment;

import ie.crystalbeauty.crystalbeauty.account.CustomerAccount;
import ie.crystalbeauty.crystalbeauty.payment.*;
import ie.crystalbeauty.crystalbeauty.professional.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.time.*;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AppointmentCancellationServiceTest {
    AppointmentRepository appointments = mock(AppointmentRepository.class);
    Clock clock = mock(Clock.class);
    Instant now = Instant.parse("2026-12-11T10:00:00Z");
    AppointmentCancellationService service = new AppointmentCancellationService(appointments, clock, true);
    Appointment a;

    @BeforeEach void setup() {
        when(clock.instant()).thenReturn(now);
        a = new Appointment();
        ReflectionTestUtils.setField(a, "id", 1L);
        a.setCustomerAccount(new CustomerAccount("Owner", "owner@example.test", "unused"));
        a.setStartTime(now.plus(Duration.ofHours(72)));
        a.setStatus(AppointmentStatus.CONFIRMED);
        a.setBookedPrice(new BigDecimal("250.00"));
        a.setDepositAmount(new BigDecimal("62.50"));
        a.setDepositStatus(DepositStatus.PAID);
        a.setCheckoutSessionId("demo_checkout_1");
        a.setPaymentIntentId("demo_payment_1");
        a.setDepositPaidAt(now.minusSeconds(3600));
        when(appointments.findById(1L)).thenReturn(Optional.of(a));
        when(appointments.findForPayment(1L)).thenReturn(Optional.of(a));
    }

    void unpaid() {
        a.setStatus(AppointmentStatus.PENDING_PAYMENT);
        a.setDepositStatus(DepositStatus.UNPAID);
        a.setPaymentIntentId(null);
        a.setDepositPaidAt(null);
        a.setHoldExpiresAt(now.plusSeconds(900));
    }

    @Test void previewShowsFullRefundWithoutChangingAppointment() {
        var preview = service.preview(1L, "owner@example.test");
        assertEquals(new BigDecimal("62.50"), preview.refundAmount());
        assertFalse(preview.alreadyCancelled());
        assertEquals(AppointmentStatus.CONFIRMED, a.getStatus());
        assertNull(a.getCancelledAt());
        assertNull(a.getRefundId());
    }

    @Test void earlyCancellationRefundsAndPreservesOriginalPaymentHistory() {
        Instant paidAt = a.getDepositPaidAt();
        service.cancel(1L, "owner@example.test", new BigDecimal("62.50"), DepositStatus.PAID);
        assertEquals(AppointmentStatus.CANCELLED, a.getStatus());
        assertEquals(DepositStatus.REFUNDED, a.getDepositStatus());
        assertEquals(new BigDecimal("62.50"), a.getRefundAmount());
        assertTrue(a.getRefundId().startsWith("demo_refund_"));
        assertEquals(now, a.getCancelledAt());
        assertEquals("demo_payment_1", a.getPaymentIntentId());
        assertEquals(paidAt, a.getDepositPaidAt());
        assertEquals(new BigDecimal("250.00"), a.getBookedPrice());
        assertEquals(new BigDecimal("62.50"), a.getDepositAmount());
        assertEquals(new BigDecimal("0.00"), a.getRemainingBalance());
        assertNull(a.getHoldExpiresAt());
    }

    @Test void exactlyFortyEightHoursGetsFullRefund() {
        a.setStartTime(now.plus(Duration.ofHours(48)));
        service.cancel(1L, "owner@example.test", new BigDecimal("62.50"), DepositStatus.PAID);
        assertEquals(DepositStatus.REFUNDED, a.getDepositStatus());
    }

    @Test void justInsideFortyEightHoursRetainsDeposit() {
        a.setStartTime(now.plus(Duration.ofHours(48)).minusNanos(1));
        service.cancel(1L, "owner@example.test", BigDecimal.ZERO, DepositStatus.PAID);
        assertEquals(AppointmentStatus.CANCELLED, a.getStatus());
        assertEquals(DepositStatus.PAID, a.getDepositStatus());
        assertEquals(new BigDecimal("0.00"), a.getRefundAmount());
        assertNull(a.getRefundId());
        assertEquals(new BigDecimal("0.00"), a.getRemainingBalance());
    }

    @Test void unpaidReservationCancelsWithoutRefund() {
        unpaid();
        service.cancel(1L, "owner@example.test", BigDecimal.ZERO, DepositStatus.UNPAID);
        assertEquals(AppointmentStatus.CANCELLED, a.getStatus());
        assertEquals(DepositStatus.UNPAID, a.getDepositStatus());
        assertEquals(new BigDecimal("0.00"), a.getRefundAmount());
        assertNull(a.getRefundId());
        assertNull(a.getHoldExpiresAt());
    }

    @Test void duplicateCancellationKeepsOriginalReferenceAmountAndTime() {
        service.cancel(1L, "owner@example.test", new BigDecimal("62.50"), DepositStatus.PAID);
        String refundId = a.getRefundId();
        Instant cancelledAt = a.getCancelledAt();
        when(clock.instant()).thenReturn(now.plus(Duration.ofDays(10)));
        service.cancel(1L, "owner@example.test", new BigDecimal("62.50"), DepositStatus.PAID);
        assertEquals(refundId, a.getRefundId());
        assertEquals(cancelledAt, a.getCancelledAt());
        assertEquals(new BigDecimal("62.50"), a.getRefundAmount());
    }

    @Test void crossingDeadlineAfterPreviewRequiresNewReview() {
        a.setStartTime(now.plus(Duration.ofHours(48)));
        var preview = service.preview(1L, "owner@example.test");
        when(clock.instant()).thenReturn(now.plusSeconds(1));
        assertThrows(IllegalArgumentException.class,
                () -> service.cancel(1L, "owner@example.test", preview.refundAmount(), DepositStatus.PAID));
        assertEquals(AppointmentStatus.CONFIRMED, a.getStatus());
        assertNull(a.getCancelledAt());
        assertEquals(new BigDecimal("0.00"), service.preview(1L, "owner@example.test").refundAmount());
    }

    @Test void paymentArrivingAfterUnpaidPreviewRequiresNewReviewEvenWhenRefundIsStillZero() {
        unpaid();
        a.setStartTime(now.plus(Duration.ofHours(24)));
        var preview = service.preview(1L, "owner@example.test");
        a.setStatus(AppointmentStatus.CONFIRMED);
        a.setDepositStatus(DepositStatus.PAID);
        a.setPaymentIntentId("demo_payment_new");
        a.setHoldExpiresAt(null);
        assertThrows(IllegalArgumentException.class,
                () -> service.cancel(1L, "owner@example.test", preview.refundAmount(), DepositStatus.UNPAID));
        assertEquals(AppointmentStatus.CONFIRMED, a.getStatus());
        assertNull(a.getCancelledAt());
    }

    @Test void browserCannotChooseItsOwnRefundAmount() {
        assertThrows(IllegalArgumentException.class,
                () -> service.cancel(1L, "owner@example.test", new BigDecimal("999.00"), DepositStatus.PAID));
        assertNull(a.getRefundId());
        assertEquals(AppointmentStatus.CONFIRMED, a.getStatus());
    }

    @Test void equivalentDecimalScaleIsAccepted() {
        service.cancel(1L, "owner@example.test", new BigDecimal("62.5"), DepositStatus.PAID);
        assertEquals(new BigDecimal("62.50"), a.getRefundAmount());
    }

    @Test void otherCustomerCannotViewOrCancel() {
        assertThrows(ResponseStatusException.class, () -> service.preview(1L, "other@example.test"));
        assertThrows(ResponseStatusException.class,
                () -> service.cancel(1L, "other@example.test", new BigDecimal("62.50"), DepositStatus.PAID));
        assertEquals(AppointmentStatus.CONFIRMED, a.getStatus());
    }

    @Test void missingAppointmentReturnsNotFound() {
        assertThrows(ResponseStatusException.class, () -> service.preview(99L, "owner@example.test"));
    }

    @Test void startedAppointmentCannotBeCancelled() {
        a.setStartTime(now);
        assertThrows(IllegalArgumentException.class,
                () -> service.cancel(1L, "owner@example.test", BigDecimal.ZERO, DepositStatus.PAID));
    }

    @Test void completedAppointmentCannotBeCancelled() {
        a.setStatus(AppointmentStatus.COMPLETED);
        assertThrows(IllegalArgumentException.class, () -> service.preview(1L, "owner@example.test"));
    }

    @Test void expiredReservationCannotBeCancelled() {
        unpaid();
        a.setStatus(AppointmentStatus.EXPIRED);
        assertThrows(IllegalArgumentException.class, () -> service.preview(1L, "owner@example.test"));
    }

    @Test void pendingHoldAtExactExpiryCannotBeCancelled() {
        unpaid();
        a.setHoldExpiresAt(now);
        assertThrows(IllegalArgumentException.class, () -> service.preview(1L, "owner@example.test"));
    }

    @Test void externalCheckoutCannotReceiveDemoRefund() {
        a.setCheckoutSessionId("cs_external");
        assertThrows(IllegalArgumentException.class, () -> service.preview(1L, "owner@example.test"));
    }

    @Test void realPaymentReferenceCannotReceiveDemoRefund() {
        a.setPaymentIntentId("pi_external");
        assertThrows(IllegalArgumentException.class, () -> service.preview(1L, "owner@example.test"));
    }

    @Test void simulatedPaidCancellationRequiresDemoMode() {
        var disabled = new AppointmentCancellationService(appointments, clock, false);
        assertThrows(IllegalArgumentException.class,
                () -> disabled.cancel(1L, "owner@example.test", new BigDecimal("62.50"), DepositStatus.PAID));
    }

    @Test void legacyCancelledRecordIsNotGivenAnInventedRefund() {
        a.setStatus(AppointmentStatus.CANCELLED);
        var result = service.cancel(1L, "owner@example.test", BigDecimal.ZERO, DepositStatus.PAID);
        assertTrue(result.alreadyCancelled());
        assertNull(result.refundAmount());
        assertNull(a.getRefundId());
        assertNull(a.getCancelledAt());
    }

    @Test void aCancelledReservationCannotLaterBePaid() {
        unpaid();
        service.cancel(1L, "owner@example.test", BigDecimal.ZERO, DepositStatus.UNPAID);
        var payments = new AppointmentPaymentService(appointments, mock(ProfessionalRepository.class), clock, true);
        assertThrows(IllegalArgumentException.class,
                () -> payments.completeDemoPayment(1L, "owner@example.test", DemoPaymentOutcome.SUCCESS));
        assertEquals(AppointmentStatus.CANCELLED, a.getStatus());
        assertNull(a.getPaymentIntentId());
    }

    @Test void fortyEightElapsedHoursIsUsedAcrossDublinClockChange() {
        ZoneId dublin = ZoneId.of("Europe/Dublin");
        Instant transition = dublin.getRules().nextTransition(Instant.parse("2027-01-01T00:00:00Z")).getInstant();
        Instant cancellation = transition.minus(Duration.ofHours(24));
        a.setStartTime(transition.plus(Duration.ofHours(24)));
        when(clock.instant()).thenReturn(cancellation);
        assertEquals(49L, Duration.between(cancellation.atZone(dublin).toLocalDateTime(),
                a.getStartTime().atZone(dublin).toLocalDateTime()).toHours());
        assertEquals(new BigDecimal("62.50"), service.preview(1L, "owner@example.test").refundAmount());
    }
}