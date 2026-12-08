package ie.crystalbeauty.crystalbeauty.payment;

import ie.crystalbeauty.crystalbeauty.account.*;
import ie.crystalbeauty.crystalbeauty.appointment.*;
import ie.crystalbeauty.crystalbeauty.beautyservice.*;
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
import java.time.temporal.TemporalAdjusters;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class DepositWebIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired AppointmentRepository appointments;
    @Autowired AppointmentService booking;
    @Autowired
    AppointmentPaymentService payments;
    @Autowired CustomerAccountRepository accounts;
    @Autowired BeautyServiceRepository services;
    @Autowired ProfessionalRepository professionals;
    @MockitoBean Clock clock;
    Appointment appointment;
    Instant now;

    @BeforeEach void setup() {
        now = Instant.now();
        when(clock.instant()).thenReturn(now);
        appointments.deleteAll();
        services.deleteAll();
        professionals.deleteAll();
        accounts.deleteAll();
        CustomerAccount account = accounts.save(new CustomerAccount("Owner", "owner@example.test", "unused"));
        Professional p = professionals.save(new Professional("Professional"));
        BeautyService service = new BeautyService();
        service.setName("Botox");
        service.setDurationMinutes(30);
        service.setPrice(new BigDecimal("250.00"));
        service.setReturningCustomerPrice(new BigDecimal("200.00"));
        service.setProfessional(p);
        service = services.save(service);
        Appointment a = new Appointment();
        a.setCustomerAccount(account);
        a.setCustomerName("Owner");
        a.setEmail("owner@example.test");
        a.setProfessional(p);
        a.setBeautyService(service);
        a.setStartTime(now.plusSeconds(86400));
        a.setEndTime(a.getStartTime().plusSeconds(1800));
        a.setHoldExpiresAt(now.plusSeconds(900));
        a.setStatus(AppointmentStatus.PENDING_PAYMENT);
        a.setBookedPrice(new BigDecimal("250.00"));
        a.setDepositAmount(new BigDecimal("62.50"));
        a.setDepositStatus(DepositStatus.UNPAID);
        appointment = appointments.save(a);
    }

    String path() { return "/appointments/" + appointment.getId() + "/deposit"; }
    Appointment stored() { return appointments.findById(appointment.getId()).orElseThrow(); }
    void start() { payments.startCheckout(appointment.getId(), "owner@example.test"); }

    @Test void loginAndCsrfRemainRequiredForCheckout() throws Exception {
        mvc.perform(post(path()).with(csrf())).andExpect(redirectedUrl("/login"));
        mvc.perform(post(path()).with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(status().isForbidden());
        mvc.perform(post(path()).with(csrf()).with(user("stranger@example.test").roles("CUSTOMER")))
                .andExpect(status().isNotFound());
    }

    @Test void checkoutSubmitRequiresCsrfAndOwnership() throws Exception {
        start();
        mvc.perform(post(path() + "/demo/submit").param("outcome", "SUCCESS")
                .with(user("owner@example.test").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(post(path() + "/demo/submit").param("outcome", "SUCCESS").with(csrf())
                .with(user("stranger@example.test").roles("CUSTOMER"))).andExpect(status().isNotFound());
        mvc.perform(get(path() + "/demo").with(user("stranger@example.test").roles("CUSTOMER")))
                .andExpect(status().isNotFound());
        assertEquals(DepositStatus.UNPAID, stored().getDepositStatus());
    }

    @Test void appointmentViewShowsSavedPriceAndDemoLabel() throws Exception {
        mvc.perform(get("/appointments/mine").with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("62.50")))
                .andExpect(content().string(containsString("Pay deposit")))
                .andExpect(content().string(containsString("all payments are simulated")));
    }

    @Test void buttonOpensLocalCheckoutWithSummaryAndNoCardFields() throws Exception {
        mvc.perform(post(path()).with(csrf()).with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(redirectedUrl(path() + "/demo"));
        String html = mvc.perform(get(path() + "/demo").with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("62.50")))
                .andExpect(content().string(containsString("187.50")))
                .andExpect(content().string(containsString("No real money")))
                .andExpect(content().string(containsString("_csrf")))
                .andReturn().getResponse().getContentAsString();
        assertFalse(html.contains("name=\"cardNumber\""));
        assertTrue(stored().getCheckoutSessionId().startsWith("demo_checkout_"));
    }

    @Test void visitingUrlCannotConfirmPayment() throws Exception {
        start();
        mvc.perform(get(path() + "/demo?outcome=SUCCESS").with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(status().isOk());
        mvc.perform(get(path() + "/return?outcome=success").with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(status().isNotFound());
        assertEquals(AppointmentStatus.PENDING_PAYMENT, stored().getStatus());
    }

    @Test void successfulDemoConfirmsAndIgnoresBrowserAmount() throws Exception {
        start();
        mvc.perform(post(path() + "/demo/submit").with(csrf())
                        .with(user("owner@example.test").roles("CUSTOMER"))
                        .param("outcome", "SUCCESS").param("amount", "0.01"))
                .andExpect(redirectedUrl("/appointments/mine"));
        Appointment paid = stored();
        assertEquals(AppointmentStatus.CONFIRMED, paid.getStatus());
        assertEquals(DepositStatus.PAID, paid.getDepositStatus());
        assertEquals(new BigDecimal("62.50"), paid.getDepositAmount());
        assertTrue(paid.getPaymentIntentId().startsWith("demo_payment_"));
        mvc.perform(get("/appointments/mine").with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Confirmed")))
                .andExpect(content().string(containsString("187.50")))
                .andExpect(content().string(containsString("Demo payment completed")));
    }

    @Test void declinedPaymentCanBeRetriedWithoutExtendingDeadline() throws Exception {
        start();
        Instant deadline = stored().getHoldExpiresAt();
        mvc.perform(post(path() + "/demo/submit").with(csrf()).param("outcome", "DECLINED")
                        .with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(redirectedUrl(path() + "/demo"));
        assertEquals(DepositStatus.UNPAID, stored().getDepositStatus());
        assertEquals(deadline, stored().getHoldExpiresAt());
        mvc.perform(post(path() + "/demo/submit").with(csrf()).param("outcome", "SUCCESS")
                        .with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(redirectedUrl("/appointments/mine"));
        assertEquals(DepositStatus.PAID, stored().getDepositStatus());
    }

    @Test void cancellingCheckoutPreservesUnpaidReservation() throws Exception {
        start();
        Instant deadline = stored().getHoldExpiresAt();
        mvc.perform(post(path() + "/demo/submit").with(csrf()).param("outcome", "CANCELLED")
                        .with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(redirectedUrl("/appointments/mine"));
        assertEquals(AppointmentStatus.PENDING_PAYMENT, stored().getStatus());
        assertEquals(deadline, stored().getHoldExpiresAt());
        assertNull(stored().getPaymentIntentId());
    }

    @Test void unknownOutcomeIsRejectedAndDuplicateSuccessIsHarmless() throws Exception {
        start();
        mvc.perform(post(path() + "/demo/submit").with(csrf()).param("outcome", "FAKE")
                .with(user("owner@example.test").roles("CUSTOMER"))).andExpect(status().isBadRequest());
        for (int i = 0; i < 2; i++) {
            mvc.perform(post(path() + "/demo/submit").with(csrf()).param("outcome", "SUCCESS")
                            .with(user("owner@example.test").roles("CUSTOMER")))
                    .andExpect(redirectedUrl("/appointments/mine"));
            if (i == 0) appointment.setPaymentIntentId(stored().getPaymentIntentId());
        }
        assertEquals(appointment.getPaymentIntentId(), stored().getPaymentIntentId());
    }

    @Test void expiredCheckoutCannotConfirmOrTakeReplacementSlot() throws Exception {
        Long serviceId = appointment.getBeautyService().getId();
        Appointment old = booking.reserve(serviceId, form(), "owner@example.test");
        payments.startCheckout(old.getId(), "owner@example.test");
        old = appointments.findById(old.getId()).orElseThrow();
        old.setHoldExpiresAt(now.minusSeconds(1));
        appointments.save(old);
        Appointment replacement = booking.reserve(serviceId, form(), "owner@example.test");
        mvc.perform(post("/appointments/" + old.getId() + "/deposit/demo/submit")
                        .with(csrf()).param("outcome", "SUCCESS")
                        .with(user("owner@example.test").roles("CUSTOMER")))
                .andExpect(redirectedUrl("/appointments/mine"));
        assertEquals(AppointmentStatus.EXPIRED, appointments.findById(old.getId()).orElseThrow().getStatus());
        assertEquals(DepositStatus.UNPAID, appointments.findById(old.getId()).orElseThrow().getDepositStatus());
        assertEquals(AppointmentStatus.PENDING_PAYMENT,
                appointments.findById(replacement.getId()).orElseThrow().getStatus());
    }

    @Test void previousCompletedBotoxAndSavedPriceRulesStillWork() {
        Long accountId = appointment.getCustomerAccount().getId();
        assertFalse(appointments.hasCompletedBotox(accountId, AppointmentStatus.COMPLETED, now));
        appointment.setStatus(AppointmentStatus.COMPLETED);
        appointments.save(appointment);
        assertFalse(appointments.hasCompletedBotox(accountId, AppointmentStatus.COMPLETED, now));
        appointment.setStartTime(now.minusSeconds(7200));
        appointment.setEndTime(now.minusSeconds(5400));
        appointments.save(appointment);
        assertTrue(appointments.hasCompletedBotox(accountId, AppointmentStatus.COMPLETED, now));
        Long serviceId = appointment.getBeautyService().getId();
        Appointment reserved = booking.reserve(serviceId, form(), "owner@example.test");
        assertEquals(new BigDecimal("200.00"), reserved.getBookedPrice());
        assertEquals(new BigDecimal("50.00"), reserved.getDepositAmount());
        BeautyService service = services.findById(serviceId).orElseThrow();
        service.setReturningCustomerPrice(new BigDecimal("800.00"));
        services.save(service);
        assertEquals(new BigDecimal("200.00"), appointments.findById(reserved.getId()).orElseThrow().getBookedPrice());
        assertThrows(IllegalArgumentException.class, () -> booking.reserve(serviceId, form(), "owner@example.test"));
    }

    @Test void registrationLoginReservationAndDemoPaymentWorkFromBeginningToEnd() throws Exception {
        String email = "new.customer@example.test";
        String password = "SchoolDemoPass!2026";
        mvc.perform(post("/register").with(csrf()).param("name", "New Customer")
                        .param("email", email).param("password", password).param("confirmPassword", password))
                .andExpect(redirectedUrl("/login?registered"));
        var login = mvc.perform(post("/login").with(csrf()).param("username", email).param("password", password))
                .andExpect(redirectedUrl("/services")).andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(session);
        mvc.perform(post("/appointments/reserve").session(session).with(csrf())
                        .param("serviceId", appointment.getBeautyService().getId().toString())
                        .param("customerName", "New Customer").param("email", email)
                        .param("date", form().getDate().toString()).param("time", "10:00"))
                .andExpect(redirectedUrl("/appointments/mine"));
        Appointment reserved = appointments.findByCustomerAccount_EmailOrderByStartTimeDesc(email).getFirst();
        String deposit = "/appointments/" + reserved.getId() + "/deposit";
        mvc.perform(post(deposit).session(session).with(csrf())).andExpect(redirectedUrl(deposit + "/demo"));
        mvc.perform(get(deposit + "/demo").session(session)).andExpect(status().isOk());
        mvc.perform(post(deposit + "/demo/submit").session(session).with(csrf()).param("outcome", "SUCCESS"))
                .andExpect(redirectedUrl("/appointments/mine"));
        mvc.perform(get("/appointments/mine").session(session))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Confirmed")));
        assertEquals(DepositStatus.PAID, appointments.findById(reserved.getId()).orElseThrow().getDepositStatus());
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