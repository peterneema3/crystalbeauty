package ie.crystalbeauty.crystalbeauty.appointment;

import ie.crystalbeauty.crystalbeauty.account.*;
import ie.crystalbeauty.crystalbeauty.beautyservice.*;
import ie.crystalbeauty.crystalbeauty.payment.*;
import ie.crystalbeauty.crystalbeauty.professional.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.*;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AppointmentCancellationWebTest {
    @Autowired MockMvc mvc;
    @Autowired AppointmentRepository appointments;
    @Autowired AppointmentService booking;
    @Autowired AppointmentPaymentService payments;
    @Autowired AppointmentCancellationService cancellations;
    @Autowired CustomerAccountRepository accounts;
    @Autowired BeautyServiceRepository services;
    @Autowired ProfessionalRepository professionals;
    @MockitoBean Clock clock;
    Instant now;
    Appointment appointment;

    @BeforeEach void setup() {
        now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        when(clock.instant()).thenReturn(now);
        appointments.deleteAll();
        services.deleteAll();
        professionals.deleteAll();
        accounts.deleteAll();
        CustomerAccount owner = accounts.save(new CustomerAccount("Owner", "owner@example.test", "unused"));
        Professional p = professionals.save(new Professional("Professional"));
        BeautyService service = new BeautyService();
        service.setName("Botox");
        service.setDurationMinutes(30);
        service.setPrice(new BigDecimal("250.00"));
        service.setProfessional(p);
        service = services.save(service);
        Appointment a = new Appointment();
        a.setCustomerAccount(owner);
        a.setCustomerName("Owner");
        a.setEmail("owner@example.test");
        a.setBeautyService(service);
        a.setProfessional(p);
        a.setStartTime(now.plus(Duration.ofHours(72)));
        a.setEndTime(a.getStartTime().plusSeconds(1800));
        a.setBookedPrice(new BigDecimal("250.00"));
        a.setDepositAmount(new BigDecimal("62.50"));
        a.setStatus(AppointmentStatus.CONFIRMED);
        a.setDepositStatus(DepositStatus.PAID);
        a.setCheckoutSessionId("demo_checkout_web");
        a.setPaymentIntentId("demo_payment_web");
        a.setDepositPaidAt(now.minusSeconds(3600));
        appointment = appointments.save(a);
    }

    String path() { return "/appointments/" + appointment.getId() + "/cancel"; }
    Appointment stored() { return appointments.findById(appointment.getId()).orElseThrow(); }

    @Test void previewRendersQuoteAndCsrfWithoutCancelling() throws Exception {
        mvc.perform(get(path()).with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("62.50")))
                .andExpect(content().string(containsString("Confirm cancellation")))
                .andExpect(content().string(containsString("_csrf")));
        assertEquals(AppointmentStatus.CONFIRMED, stored().getStatus());
    }

    @Test void earlyCancellationRefundsAndRendersRecordedResult() throws Exception {
        mvc.perform(post(path()).with(csrf()).with(user("owner@example.test").roles("CUSTOMER"))
                        .param("expectedRefundAmount", "62.50").param("expectedDepositStatus", "PAID"))
                .andExpect(redirectedUrl("/appointments/mine"));
        Appointment a = stored();
        assertEquals(AppointmentStatus.CANCELLED, a.getStatus());
        assertEquals(DepositStatus.REFUNDED, a.getDepositStatus());
        assertEquals(new BigDecimal("62.50"), a.getRefundAmount());
        assertEquals(now, a.getCancelledAt());
        assertTrue(a.getRefundId().startsWith("demo_refund_"));
        mvc.perform(get("/appointments/mine").with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Demo deposit refund recorded")))
                .andExpect(content().string(containsString(a.getRefundId())))
                .andExpect(content().string(not(containsString("Remaining balance at reception"))));
    }

    @Test void lateCancellationRetainsDepositWithNoRemainingBalance() throws Exception {
        appointment.setStartTime(now.plus(Duration.ofHours(24)));
        appointment.setEndTime(appointment.getStartTime().plusSeconds(1800));
        appointments.save(appointment);
        mvc.perform(post(path()).with(csrf()).with(user("owner@example.test").roles("CUSTOMER"))
                        .param("expectedRefundAmount", "0.00").param("expectedDepositStatus", "PAID"))
                .andExpect(redirectedUrl("/appointments/mine"));
        assertEquals(DepositStatus.PAID, stored().getDepositStatus());
        assertEquals(new BigDecimal("0.00"), stored().getRefundAmount());
        assertEquals(new BigDecimal("0.00"), stored().getRemainingBalance());
        assertNull(stored().getRefundId());
        mvc.perform(get("/appointments/mine").with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(content().string(containsString("Demo deposit retained")));
    }

    @Test void cancellationAtExactlyFortyEightHoursRefunds() throws Exception {
        appointment.setStartTime(now.plus(Duration.ofHours(48)));
        appointment.setEndTime(appointment.getStartTime().plusSeconds(1800));
        appointments.save(appointment);
        mvc.perform(post(path()).with(csrf()).with(user("owner@example.test").roles("CUSTOMER"))
                        .param("expectedRefundAmount", "62.50").param("expectedDepositStatus", "PAID"))
                .andExpect(redirectedUrl("/appointments/mine"));
        assertEquals(DepositStatus.REFUNDED, stored().getDepositStatus());
    }

    @Test void loginOwnershipAndCsrfAreRequired() throws Exception {
        mvc.perform(get(path())).andExpect(redirectedUrl("/login"));
        mvc.perform(get(path()).with(user("other@example.test").roles("CUSTOMER")))
                .andExpect(status().isNotFound());
        mvc.perform(post(path()).with(user("owner@example.test").roles("CUSTOMER"))
                        .param("expectedRefundAmount", "62.50").param("expectedDepositStatus", "PAID"))
                .andExpect(status().isForbidden());
        mvc.perform(post(path()).with(csrf()).with(user("other@example.test").roles("CUSTOMER"))
                        .param("expectedRefundAmount", "62.50").param("expectedDepositStatus", "PAID"))
                .andExpect(status().isNotFound());
        assertEquals(AppointmentStatus.CONFIRMED, stored().getStatus());
    }

    @Test void aUrlOrTamperedRefundCannotCancelAppointment() throws Exception {
        mvc.perform(get(path() + "?expectedRefundAmount=999&confirm=true")
                .with(user("owner@example.test").roles("CUSTOMER"))).andExpect(status().isOk());
        mvc.perform(post(path()).with(csrf()).with(user("owner@example.test").roles("CUSTOMER"))
                        .param("expectedRefundAmount", "999.00").param("expectedDepositStatus", "PAID"))
                .andExpect(redirectedUrl(path()));
        assertEquals(AppointmentStatus.CONFIRMED, stored().getStatus());
        assertNull(stored().getRefundId());
    }

    @Test void crossingDeadlineRequiresReviewBeforeDepositCanBeRetained() throws Exception {
        appointment.setStartTime(now.plus(Duration.ofHours(48)));
        appointments.save(appointment);
        mvc.perform(get(path()).with(user("owner@example.test").roles("CUSTOMER"))).andExpect(status().isOk());
        when(clock.instant()).thenReturn(now.plusSeconds(1));
        mvc.perform(post(path()).with(csrf()).with(user("owner@example.test").roles("CUSTOMER"))
                        .param("expectedRefundAmount", "62.50").param("expectedDepositStatus", "PAID"))
                .andExpect(redirectedUrl(path()));
        assertEquals(AppointmentStatus.CONFIRMED, stored().getStatus());
        mvc.perform(get(path()).with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(content().string(containsString("less than 48 hours")));
        mvc.perform(post(path()).with(csrf()).with(user("owner@example.test").roles("CUSTOMER"))
                        .param("expectedRefundAmount", "0.00").param("expectedDepositStatus", "PAID"))
                .andExpect(redirectedUrl("/appointments/mine"));
        assertEquals(AppointmentStatus.CANCELLED, stored().getStatus());
    }

    @Test void unpaidCancellationPreventsLaterPaymentFromOldCheckout() throws Exception {
        appointment.setStatus(AppointmentStatus.PENDING_PAYMENT);
        appointment.setDepositStatus(DepositStatus.UNPAID);
        appointment.setPaymentIntentId(null);
        appointment.setHoldExpiresAt(now.plusSeconds(900));
        appointments.save(appointment);
        mvc.perform(post(path()).with(csrf()).with(user("owner@example.test").roles("CUSTOMER"))
                        .param("expectedRefundAmount", "0.00").param("expectedDepositStatus", "UNPAID"))
                .andExpect(redirectedUrl("/appointments/mine"));
        mvc.perform(post("/appointments/" + appointment.getId() + "/deposit/demo/submit")
                        .with(csrf()).with(user("owner@example.test").roles("CUSTOMER")).param("outcome", "SUCCESS"))
                .andExpect(redirectedUrl("/appointments/mine"));
        assertEquals(AppointmentStatus.CANCELLED, stored().getStatus());
        assertEquals(DepositStatus.UNPAID, stored().getDepositStatus());
        assertNull(stored().getPaymentIntentId());
    }

    @Test void paymentAfterPreviewRequiresNewReviewEvenWhenRefundAmountHasNotChanged() throws Exception {
        appointment.setStartTime(now.plus(Duration.ofHours(24)));
        appointment.setStatus(AppointmentStatus.PENDING_PAYMENT);
        appointment.setDepositStatus(DepositStatus.UNPAID);
        appointment.setPaymentIntentId(null);
        appointment.setHoldExpiresAt(now.plusSeconds(900));
        appointments.save(appointment);
        mvc.perform(get(path()).with(user("owner@example.test").roles("CUSTOMER"))).andExpect(status().isOk());
        payments.completeDemoPayment(appointment.getId(), "owner@example.test", DemoPaymentOutcome.SUCCESS);
        mvc.perform(post(path()).with(csrf()).with(user("owner@example.test").roles("CUSTOMER"))
                        .param("expectedRefundAmount", "0.00").param("expectedDepositStatus", "UNPAID"))
                .andExpect(redirectedUrl(path()));
        assertEquals(AppointmentStatus.CONFIRMED, stored().getStatus());
    }

    @Test void repeatCancellationDoesNotCreateAnotherRefund() throws Exception {
        String reference = null;
        Instant cancelled = null;
        for (int i = 0; i < 2; i++) {
            mvc.perform(post(path()).with(csrf()).with(user("owner@example.test").roles("CUSTOMER"))
                            .param("expectedRefundAmount", "62.50").param("expectedDepositStatus", "PAID"))
                    .andExpect(redirectedUrl("/appointments/mine"));
            if (i == 0) { reference = stored().getRefundId(); cancelled = stored().getCancelledAt(); }
        }
        assertEquals(reference, stored().getRefundId());
        assertEquals(cancelled, stored().getCancelledAt());
        mvc.perform(get(path()).with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(content().string(not(containsString("Confirm cancellation"))));
    }

    @Test void missingPreviewAcknowledgementIsRejected() throws Exception {
        mvc.perform(post(path()).with(csrf()).with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(status().isBadRequest());
        assertEquals(AppointmentStatus.CONFIRMED, stored().getStatus());
    }

    @Test void cancelledBookingReleasesTimeForAnotherReservation() {
        Long serviceId = appointment.getBeautyService().getId();
        Appointment first = booking.reserve(serviceId, form(), "owner@example.test");
        payments.startCheckout(first.getId(), "owner@example.test");
        payments.completeDemoPayment(first.getId(), "owner@example.test", DemoPaymentOutcome.SUCCESS);
        assertThrows(IllegalArgumentException.class, () -> booking.reserve(serviceId, form(), "owner@example.test"));
        cancellations.cancel(first.getId(), "owner@example.test", new BigDecimal("62.50"), DepositStatus.PAID);
        Appointment replacement = booking.reserve(serviceId, form(), "owner@example.test");
        assertNotEquals(first.getId(), replacement.getId());
        assertEquals(AppointmentStatus.PENDING_PAYMENT, replacement.getStatus());
    }

    @Test void completeCustomerJourneyEndsWithCancellationAndDemoRefund() throws Exception {
        String email = "cancel.customer@example.test";
        String password = "SchoolDemoPass!2026";
        mvc.perform(post("/register").with(csrf()).param("name", "Customer").param("email", email)
                        .param("password", password).param("confirmPassword", password))
                .andExpect(redirectedUrl("/login?registered"));
        var login = mvc.perform(post("/login").with(csrf()).param("username", email).param("password", password))
                .andExpect(redirectedUrl("/services")).andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(session);
        mvc.perform(post("/appointments/reserve").session(session).with(csrf())
                        .param("serviceId", appointment.getBeautyService().getId().toString())
                        .param("customerName", "Customer").param("email", email)
                        .param("date", form().getDate().toString()).param("time", "10:00"))
                .andExpect(redirectedUrl("/appointments/mine"));
        Appointment a = appointments.findByCustomerAccount_EmailOrderByStartTimeDesc(email).getFirst();
        String deposit = "/appointments/" + a.getId() + "/deposit";
        mvc.perform(post(deposit).session(session).with(csrf())).andExpect(redirectedUrl(deposit + "/demo"));
        mvc.perform(post(deposit + "/demo/submit").session(session).with(csrf()).param("outcome", "SUCCESS"))
                .andExpect(redirectedUrl("/appointments/mine"));
        String cancel = "/appointments/" + a.getId() + "/cancel";
        mvc.perform(get(cancel).session(session)).andExpect(status().isOk());
        mvc.perform(post(cancel).session(session).with(csrf())
                        .param("expectedRefundAmount", "62.50").param("expectedDepositStatus", "PAID"))
                .andExpect(redirectedUrl("/appointments/mine"));
        mvc.perform(get("/appointments/mine").session(session))
                .andExpect(content().string(containsString("Cancelled")))
                .andExpect(content().string(containsString("demo_refund_")));
        assertEquals(DepositStatus.REFUNDED, appointments.findById(a.getId()).orElseThrow().getDepositStatus());
    }

    AppointmentForm form() {
        AppointmentForm form = new AppointmentForm();
        form.setCustomerName("Owner");
        form.setEmail("owner@example.test");
        form.setDate(LocalDate.now(ZoneId.of("Europe/Dublin")).plusDays(7)
                .with(TemporalAdjusters.nextOrSame(DayOfWeek.WEDNESDAY)));
        form.setTime(LocalTime.of(10, 0));
        return form;
    }
}