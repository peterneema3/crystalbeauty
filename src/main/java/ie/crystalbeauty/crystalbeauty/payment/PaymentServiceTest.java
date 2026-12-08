package ie.crystalbeauty.crystalbeauty.payment;

import ie.crystalbeauty.crystalbeauty.account.CustomerAccount;
import ie.crystalbeauty.crystalbeauty.appointment.*;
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

class AppointmentPaymentServiceTest {
    AppointmentRepository appointments = mock(AppointmentRepository.class);
    ProfessionalRepository professionals = mock(ProfessionalRepository.class);
    Clock clock = mock(Clock.class);
    Instant now = Instant.parse("2026-12-07T10:00:00Z");
    AppointmentPaymentService payments = new AppointmentPaymentService(appointments, professionals, clock, true);
    Appointment a;

    @BeforeEach void setup() {
        when(clock.instant()).thenReturn(now);
        a = new Appointment();
        ReflectionTestUtils.setField(a, "id", 1L);
        a.setCustomerAccount(new CustomerAccount("Owner", "owner@example.test", "unused"));
        Professional p = new Professional("Professional");
        p.setId(2L);
        a.setProfessional(p);
        a.setStartTime(now.plusSeconds(86400));
        a.setHoldExpiresAt(now.plusSeconds(900));
        a.setStatus(AppointmentStatus.PENDING_PAYMENT);
        a.setBookedPrice(new BigDecimal("250.00"));
        a.setDepositAmount(new BigDecimal("62.50"));
        a.setDepositStatus(DepositStatus.UNPAID);
        when(appointments.findForPayment(1L)).thenReturn(Optional.of(a));
        when(appointments.findById(1L)).thenReturn(Optional.of(a));
        when(professionals.findForBooking(2L)).thenReturn(Optional.of(p));
    }

    void start() { payments.startCheckout(1L, "owner@example.test"); }

    @Test void ownerStartsLocalCheckoutAndRepeatedClicksReuseItsReference() {
        assertEquals("/appointments/1/deposit/demo", payments.startCheckout(1L, "owner@example.test"));
        String reference = a.getCheckoutSessionId();
        start();
        assertTrue(reference.startsWith("demo_checkout_"));
        assertEquals(reference, a.getCheckoutSessionId());
        assertEquals(DepositStatus.UNPAID, a.getDepositStatus());
    }

    @Test void otherCustomerCannotStartViewOrCompleteCheckout() {
        assertThrows(ResponseStatusException.class, () -> payments.startCheckout(1L, "other@example.test"));
        start();
        assertThrows(ResponseStatusException.class, () -> payments.getDemoCheckout(1L, "other@example.test"));
        assertThrows(ResponseStatusException.class,
                () -> payments.completeDemoPayment(1L, "other@example.test", DemoPaymentOutcome.SUCCESS));
        assertEquals(DepositStatus.UNPAID, a.getDepositStatus());
    }

    @Test void missingReservationReturnsNotFound() {
        assertThrows(ResponseStatusException.class, () -> payments.startCheckout(99L, "owner@example.test"));
    }

    @Test void expiredReservationCannotOpenCheckout() {
        a.setHoldExpiresAt(now);
        assertThrows(IllegalArgumentException.class, this::start);
    }

    @Test void olderReservationWithoutSavedPriceCannotOpenCheckout() {
        a.setBookedPrice(null);
        assertThrows(IllegalArgumentException.class, this::start);
    }

    @Test void externalProviderCheckoutCannotBecomeDemoPayment() {
        a.setCheckoutSessionId("cs_test_external");
        assertThrows(IllegalArgumentException.class, this::start);
        assertThrows(IllegalArgumentException.class,
                () -> payments.completeDemoPayment(1L, "owner@example.test", DemoPaymentOutcome.SUCCESS));
    }

    @Test void successConfirmsAndStoresClearlyMarkedDemoReference() {
        start();
        String message = payments.completeDemoPayment(1L, "owner@example.test", DemoPaymentOutcome.SUCCESS);
        assertEquals(AppointmentStatus.CONFIRMED, a.getStatus());
        assertEquals(DepositStatus.PAID, a.getDepositStatus());
        assertTrue(a.getPaymentIntentId().startsWith("demo_payment_"));
        assertEquals(now, a.getDepositPaidAt());
        assertEquals(new BigDecimal("187.50"), a.getRemainingBalance());
        assertNull(a.getHoldExpiresAt());
        assertTrue(message.contains("No real money"));
    }

    @Test void duplicateSubmissionDoesNotCreateAnotherPayment() {
        start();
        payments.completeDemoPayment(1L, "owner@example.test", DemoPaymentOutcome.SUCCESS);
        String reference = a.getPaymentIntentId();
        Instant paidAt = a.getDepositPaidAt();
        when(clock.instant()).thenReturn(now.plusSeconds(20));
        String message = payments.completeDemoPayment(1L, "owner@example.test", DemoPaymentOutcome.SUCCESS);
        assertEquals(reference, a.getPaymentIntentId());
        assertEquals(paidAt, a.getDepositPaidAt());
        assertTrue(message.contains("already recorded"));
    }

    @Test void declinedPaymentKeepsOriginalHoldAndCanBeRetried() {
        start();
        Instant deadline = a.getHoldExpiresAt();
        payments.completeDemoPayment(1L, "owner@example.test", DemoPaymentOutcome.DECLINED);
        assertEquals(AppointmentStatus.PENDING_PAYMENT, a.getStatus());
        assertEquals(DepositStatus.UNPAID, a.getDepositStatus());
        assertEquals(deadline, a.getHoldExpiresAt());
        assertNull(a.getPaymentIntentId());
        payments.completeDemoPayment(1L, "owner@example.test", DemoPaymentOutcome.SUCCESS);
        assertEquals(AppointmentStatus.CONFIRMED, a.getStatus());
    }

    @Test void cancellingCheckoutDoesNotCancelBookingOrExtendHold() {
        start();
        Instant deadline = a.getHoldExpiresAt();
        payments.completeDemoPayment(1L, "owner@example.test", DemoPaymentOutcome.CANCELLED);
        assertEquals(AppointmentStatus.PENDING_PAYMENT, a.getStatus());
        assertEquals(DepositStatus.UNPAID, a.getDepositStatus());
        assertEquals(deadline, a.getHoldExpiresAt());
        assertNull(a.getPaymentIntentId());
    }

    @Test void paymentAtExactDeadlineExpiresWithoutConfirming() {
        start();
        when(clock.instant()).thenReturn(a.getHoldExpiresAt());
        payments.completeDemoPayment(1L, "owner@example.test", DemoPaymentOutcome.SUCCESS);
        assertEquals(AppointmentStatus.EXPIRED, a.getStatus());
        assertEquals(DepositStatus.UNPAID, a.getDepositStatus());
        assertNull(a.getPaymentIntentId());
    }

    @Test void deadlineIsRecheckedAfterAcquiringProfessionalLock() {
        start();
        when(professionals.findForBooking(2L)).thenAnswer(invocation -> {
            when(clock.instant()).thenReturn(a.getHoldExpiresAt());
            return Optional.of(a.getProfessional());
        });
        payments.completeDemoPayment(1L, "owner@example.test", DemoPaymentOutcome.SUCCESS);
        assertEquals(AppointmentStatus.EXPIRED, a.getStatus());
        assertNull(a.getPaymentIntentId());
    }

    @Test void submittingWithoutOpeningCheckoutIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> payments.completeDemoPayment(1L, "owner@example.test", DemoPaymentOutcome.SUCCESS));
        assertEquals(DepositStatus.UNPAID, a.getDepositStatus());
    }

    @Test void checkingStatusCannotMarkAnUnpaidReservationPaid() {
        start();
        payments.checkCustomerPayment(1L, "owner@example.test");
        assertEquals(AppointmentStatus.PENDING_PAYMENT, a.getStatus());
        assertEquals(DepositStatus.UNPAID, a.getDepositStatus());
    }

    @Test void backgroundExpiryReleasesOnlyUnpaidExpiredHolds() {
        a.setHoldExpiresAt(now.minusSeconds(1));
        payments.expireReservation(1L);
        assertEquals(AppointmentStatus.EXPIRED, a.getStatus());
        a.setStatus(AppointmentStatus.CONFIRMED);
        a.setDepositStatus(DepositStatus.PAID);
        payments.expireReservation(1L);
        assertEquals(AppointmentStatus.CONFIRMED, a.getStatus());
    }

    @Test void demoMustBeExplicitlyEnabled() {
        AppointmentPaymentService disabled = new AppointmentPaymentService(appointments, professionals, clock, false);
        assertThrows(IllegalArgumentException.class, () -> disabled.startCheckout(1L, "owner@example.test"));
    }
}