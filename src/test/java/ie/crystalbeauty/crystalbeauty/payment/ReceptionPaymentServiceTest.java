package ie.crystalbeauty.crystalbeauty.payment;

import ie.crystalbeauty.crystalbeauty.account.*;
import ie.crystalbeauty.crystalbeauty.appointment.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.*;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReceptionPaymentServiceTest {
    final AppointmentRepository appointments = mock(AppointmentRepository.class);
    final CustomerAccountRepository accounts = mock(CustomerAccountRepository.class);
    final Clock clock = mock(Clock.class);
    final Instant now = Instant.parse("2026-12-11T12:00:00Z");
    final CustomerAccount staff = new CustomerAccount("Staff", "staff@example.test", "unused", AccountRole.STAFF);
    final ReceptionPaymentService service = new ReceptionPaymentService(appointments, accounts, clock, true);
    Appointment a;

    @BeforeEach void setup() {
        when(clock.instant()).thenReturn(now);
        when(accounts.findByEmail("staff@example.test")).thenReturn(Optional.of(staff));
        a = new Appointment();
        a.setStartTime(now.minusSeconds(7200));
        a.setEndTime(now.minusSeconds(3600));
        a.setStatus(AppointmentStatus.CONFIRMED);
        a.setDepositStatus(DepositStatus.PAID);
        a.setBookedPrice(new BigDecimal("200.00"));
        a.setDepositAmount(new BigDecimal("50.00"));
        a.setPaymentIntentId("demo_payment_test");
        a.setCheckoutSessionId("demo_checkout_test");
        a.setDepositPaidAt(now.minus(Duration.ofDays(3)));
        when(appointments.findForPayment(1L)).thenReturn(Optional.of(a));
    }

    void pay(ReceptionPaymentMethod method) {
        service.record(1L, "staff@example.test", method, new BigDecimal("150.00"));
    }

    @Test void cashSettlementStoresAuditAndLeavesSavedPriceAndDepositUntouched() {
        Instant depositTime = a.getDepositPaidAt();
        pay(ReceptionPaymentMethod.CASH);
        assertEquals(new BigDecimal("150.00"), a.getReceptionAmount());
        assertEquals(new BigDecimal("0.00"), a.getRemainingBalance());
        assertEquals(ReceptionPaymentMethod.CASH, a.getReceptionPaymentMethod());
        assertTrue(a.getReceptionPaymentReference().startsWith("demo_reception_"));
        assertEquals(now, a.getReceptionPaidAt());
        assertSame(staff, a.getReceptionPaidBy());
        assertEquals(AppointmentStatus.CONFIRMED, a.getStatus());
        assertEquals(new BigDecimal("200.00"), a.getBookedPrice());
        assertEquals(new BigDecimal("50.00"), a.getDepositAmount());
        assertEquals(depositTime, a.getDepositPaidAt());
        assertEquals("demo_payment_test", a.getPaymentIntentId());
    }

    @Test void cardIsAValidSimulatedMethod() { pay(ReceptionPaymentMethod.CARD); assertEquals(ReceptionPaymentMethod.CARD, a.getReceptionPaymentMethod()); }
    @Test void mobileIsAValidSimulatedMethod() { pay(ReceptionPaymentMethod.MOBILE); assertEquals(ReceptionPaymentMethod.MOBILE, a.getReceptionPaymentMethod()); }

    @Test void recordedAmountUsesExactSavedMoneyInsteadOfRecalculatingTheDeposit() {
        a.setBookedPrice(new BigDecimal("133.34")); a.setDepositAmount(new BigDecimal("33.33"));
        service.record(1L, "staff@example.test", ReceptionPaymentMethod.CARD, new BigDecimal("100.01"));
        assertEquals(new BigDecimal("100.01"), a.getReceptionAmount());
        assertEquals(new BigDecimal("0.00"), a.getRemainingBalance());
    }

    @Test void alteredOrMissingAmountAndMissingMethodCannotRecordPayment() {
        for (BigDecimal amount : new BigDecimal[]{null, BigDecimal.ZERO, new BigDecimal("149.99"), new BigDecimal("999.00")}) {
            assertThrows(IllegalArgumentException.class, () -> service.record(1L, "staff@example.test", ReceptionPaymentMethod.CARD, amount));
        }
        assertThrows(IllegalArgumentException.class, () -> service.record(1L, "staff@example.test", null, new BigDecimal("150.00")));
        assertFalse(a.hasReceptionPaymentData());
    }

    @Test void equivalentDecimalScaleIsAccepted() {
        service.record(1L, "staff@example.test", ReceptionPaymentMethod.CASH, new BigDecimal("150"));
        assertEquals(new BigDecimal("150.00"), a.getReceptionAmount());
    }

    @Test void duplicateSubmissionKeepsTheOriginalReferenceTimeMethodAndStaff() {
        pay(ReceptionPaymentMethod.CASH);
        String ref = a.getReceptionPaymentReference();
        when(clock.instant()).thenReturn(now.plusSeconds(60));
        String result = service.record(1L, "staff@example.test", ReceptionPaymentMethod.MOBILE, new BigDecimal("999.00"));
        assertTrue(result.contains("already recorded"));
        assertEquals(ref, a.getReceptionPaymentReference());
        assertEquals(now, a.getReceptionPaidAt());
        assertEquals(ReceptionPaymentMethod.CASH, a.getReceptionPaymentMethod());
        assertSame(staff, a.getReceptionPaidBy());
    }

    @Test void anAdministratorCanRecordPayment() {
        CustomerAccount admin = new CustomerAccount("Admin", "admin@example.test", "unused", AccountRole.ADMIN);
        when(accounts.findByEmail("admin@example.test")).thenReturn(Optional.of(admin));
        service.record(1L, "admin@example.test", ReceptionPaymentMethod.CARD, new BigDecimal("150.00"));
        assertSame(admin, a.getReceptionPaidBy());
    }

    @Test void customerDisabledAndMissingStaffAreRejectedByServiceAsWellAsWebSecurity() {
        when(accounts.findByEmail("customer@example.test")).thenReturn(Optional.of(new CustomerAccount("Customer", "customer@example.test", "unused")));
        assertThrows(ResponseStatusException.class, () -> service.record(1L, "customer@example.test", ReceptionPaymentMethod.CASH, new BigDecimal("150.00")));
        staff.setEnabled(false);
        assertThrows(ResponseStatusException.class, () -> pay(ReceptionPaymentMethod.CASH));
        assertThrows(ResponseStatusException.class, () -> service.complete(1L, "staff@example.test"));
        assertThrows(ResponseStatusException.class, () -> service.complete(1L, "missing@example.test"));
        assertFalse(a.hasReceptionPaymentData());
    }

    @Test void missingAppointmentReturns404() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.record(99L, "staff@example.test", ReceptionPaymentMethod.CASH, new BigDecimal("150.00")));
        assertEquals(404, error.getStatusCode().value());
    }

    @Test void cancelledExpiredAndUnconfirmedAppointmentsCannotBeSettledOrCompleted() {
        for (AppointmentStatus status : new AppointmentStatus[]{AppointmentStatus.CANCELLED, AppointmentStatus.EXPIRED, AppointmentStatus.PENDING_PAYMENT}) {
            a.setStatus(status);
            assertThrows(IllegalArgumentException.class, () -> pay(ReceptionPaymentMethod.CASH));
            assertThrows(IllegalArgumentException.class, () -> service.complete(1L, "staff@example.test"));
        }
        assertFalse(a.hasReceptionPaymentData());
    }

    @Test void unpaidAndRefundedDepositsCannotBeSettled() {
        for (DepositStatus status : new DepositStatus[]{DepositStatus.UNPAID, DepositStatus.REFUNDED, DepositStatus.REFUND_PENDING}) {
            a.setDepositStatus(status);
            assertThrows(IllegalArgumentException.class, () -> pay(ReceptionPaymentMethod.CASH));
        }
    }

    @Test void legacyOrInvalidPricesNeedReview() {
        a.setBookedPrice(null);
        assertThrows(IllegalArgumentException.class, () -> pay(ReceptionPaymentMethod.CASH));
        a.setBookedPrice(new BigDecimal("40.00"));
        assertThrows(IllegalArgumentException.class, () -> pay(ReceptionPaymentMethod.CASH));
        a.setBookedPrice(new BigDecimal("200.00")); a.setDepositAmount(null);
        assertThrows(IllegalArgumentException.class, () -> pay(ReceptionPaymentMethod.CASH));
    }

    @Test void externalPaymentReferencesCannotBeUsedForDemoSettlement() {
        a.setPaymentIntentId("pi_external");
        assertThrows(IllegalArgumentException.class, () -> pay(ReceptionPaymentMethod.CASH));
        a.setPaymentIntentId("demo_payment_test"); a.setCheckoutSessionId("cs_external");
        assertThrows(IllegalArgumentException.class, () -> pay(ReceptionPaymentMethod.CASH));
    }

    @Test void disabledDemoModeCannotWritePaymentsOrCompletion() {
        ReceptionPaymentService disabled = new ReceptionPaymentService(appointments, accounts, clock, false);
        assertThrows(IllegalArgumentException.class, () -> disabled.record(1L, "staff@example.test", ReceptionPaymentMethod.CARD, new BigDecimal("150.00")));
        assertThrows(IllegalArgumentException.class, () -> disabled.complete(1L, "staff@example.test"));
    }

    @Test void justBeforeScheduledEndCannotSettleOrComplete() {
        a.setEndTime(now.plusNanos(1));
        assertThrows(IllegalArgumentException.class, () -> pay(ReceptionPaymentMethod.CASH));
        assertThrows(IllegalArgumentException.class, () -> service.complete(1L, "staff@example.test"));
        assertFalse(service.assess(a).canRecord());
    }

    @Test void exactlyAtScheduledEndCanSettleAndComplete() {
        a.setEndTime(now);
        pay(ReceptionPaymentMethod.CARD);
        service.complete(1L, "staff@example.test");
        assertEquals(AppointmentStatus.COMPLETED, a.getStatus());
    }

    @Test void completionRequiresFullPayment() {
        assertThrows(IllegalArgumentException.class, () -> service.complete(1L, "staff@example.test"));
        assertEquals(AppointmentStatus.CONFIRMED, a.getStatus());
        assertNull(a.getCompletedAt());
    }

    @Test void completionStoresStaffAndTimeAndDuplicateKeepsBoth() {
        pay(ReceptionPaymentMethod.CARD);
        assertTrue(service.assess(a).canComplete());
        service.complete(1L, "staff@example.test");
        String ref = a.getReceptionPaymentReference();
        when(clock.instant()).thenReturn(now.plus(Duration.ofDays(1)));
        service.complete(1L, "staff@example.test");
        assertEquals(now, a.getCompletedAt());
        assertSame(staff, a.getCompletedBy());
        assertEquals(ref, a.getReceptionPaymentReference());
        assertFalse(service.assess(a).canComplete());
    }

    @Test void repeatedPaymentAfterCompletionDoesNotChargeAgain() {
        pay(ReceptionPaymentMethod.CASH); service.complete(1L, "staff@example.test");
        String ref = a.getReceptionPaymentReference(); pay(ReceptionPaymentMethod.MOBILE);
        assertEquals(ref, a.getReceptionPaymentReference());
        assertEquals(AppointmentStatus.COMPLETED, a.getStatus());
    }

    @Test void partialReceiptBlocksBothActionsInsteadOfOverwritingHistory() {
        a.setReceptionPaymentReference("demo_reception_partial");
        assertThrows(IllegalArgumentException.class, () -> pay(ReceptionPaymentMethod.CASH));
        assertThrows(IllegalArgumentException.class, () -> service.complete(1L, "staff@example.test"));
        assertFalse(service.assess(a).canRecord());
        assertFalse(service.assess(a).canComplete());
        assertEquals("demo_reception_partial", a.getReceptionPaymentReference());
    }

    @Test void anOverpaidReceiptCannotBeCompleted() {
        pay(ReceptionPaymentMethod.CASH); a.setReceptionAmount(new BigDecimal("151.00"));
        assertThrows(IllegalArgumentException.class, () -> service.complete(1L, "staff@example.test"));
        assertEquals(AppointmentStatus.CONFIRMED, a.getStatus());
    }

    @Test void fullPriceCoveredByDepositNeedsNoExtraPayment() {
        a.setDepositAmount(new BigDecimal("200.00"));
        assertThrows(IllegalArgumentException.class, () -> service.record(1L, "staff@example.test", ReceptionPaymentMethod.CASH, BigDecimal.ZERO));
        assertTrue(service.assess(a).canComplete());
        service.complete(1L, "staff@example.test");
        assertEquals(AppointmentStatus.COMPLETED, a.getStatus());
        assertFalse(a.hasReceptionPaymentData());
    }

    @Test void historicalCompletedAppointmentDoesNotReceiveInventedAudit() {
        a.setStatus(AppointmentStatus.COMPLETED);
        service.complete(1L, "staff@example.test");
        assertNull(a.getCompletedAt()); assertNull(a.getCompletedBy());
        assertFalse(a.hasReceptionPaymentData());
    }

    @Test void customerCancellationCannotIgnoreAnImportedReceptionPayment() {
        pay(ReceptionPaymentMethod.CASH);
        a.setCustomerAccount(new CustomerAccount("Customer", "customer@example.test", "unused"));
        a.setStartTime(now.plus(Duration.ofDays(3)));
        when(appointments.findById(1L)).thenReturn(Optional.of(a));
        var cancellations = new AppointmentCancellationService(appointments, clock, true);
        assertThrows(IllegalArgumentException.class, () -> cancellations.preview(1L, "customer@example.test"));
        assertEquals(AppointmentStatus.CONFIRMED, a.getStatus());
    }
}