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
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.jpa.open-in-view=false")
@AutoConfigureMockMvc
class ReceptionPaymentWebTest {
    private static final String PASSWORD = "SchoolDemoPass!2026";
    private static final String HASH = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode(PASSWORD);
    @Autowired MockMvc mvc;
    @Autowired AppointmentRepository appointments;
    @Autowired CustomerAccountRepository accounts;
    @Autowired BeautyServiceRepository services;
    @Autowired ProfessionalRepository professionals;
    @Autowired ReceptionPaymentService reception;
    @Autowired AppointmentService booking;
    @MockitoBean Clock clock;
    Instant now;
    CustomerAccount customer;
    CustomerAccount staff;
    BeautyService treatment;
    Appointment appointment;

    @BeforeEach void setup() {
        now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        when(clock.instant()).thenReturn(now);
        appointments.deleteAll(); services.deleteAll(); professionals.deleteAll(); accounts.deleteAll();
        customer = accounts.save(new CustomerAccount("Customer", "customer@example.test", HASH));
        staff = accounts.save(new CustomerAccount("Reception Staff", "staff@example.test", HASH, AccountRole.STAFF));
        accounts.save(new CustomerAccount("Admin", "admin@example.test", HASH, AccountRole.ADMIN));
        Professional p = professionals.save(new Professional("Professional"));
        BeautyService service = new BeautyService();
        service.setName("Botox"); service.setPrice(new BigDecimal("200.00"));
        service.setReturningCustomerPrice(new BigDecimal("150.00"));
        service.setDurationMinutes(30); service.setProfessional(p);
        treatment = services.save(service);
        appointment = savedAppointment();
    }

    Appointment savedAppointment() {
        Appointment a = new Appointment();
        a.setCustomerAccount(customer); a.setCustomerName(customer.getName()); a.setEmail(customer.getEmail());
        a.setBeautyService(treatment); a.setProfessional(treatment.getProfessional());
        a.setStartTime(now.minusSeconds(7200)); a.setEndTime(now.minusSeconds(3600));
        a.setStatus(AppointmentStatus.CONFIRMED); a.setDepositStatus(DepositStatus.PAID);
        a.setBookedPrice(new BigDecimal("200.00")); a.setDepositAmount(new BigDecimal("50.00"));
        a.setDepositPaidAt(now.minus(Duration.ofDays(3)));
        a.setCheckoutSessionId("demo_checkout_" + UUID.randomUUID());
        a.setPaymentIntentId("demo_payment_" + UUID.randomUUID());
        return appointments.save(a);
    }

    String path() { return "/staff/appointments/" + appointment.getId(); }
    Appointment stored() { return appointments.findById(appointment.getId()).orElseThrow(); }
    void pay() { reception.record(appointment.getId(), "staff@example.test", ReceptionPaymentMethod.CASH, new BigDecimal("150.00")); }

    @Test void staffCanReviewAmountMethodsAndCsrfWithoutRecordingPayment() throws Exception {
        mvc.perform(get(path()).with(user("staff@example.test").roles("STAFF")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("150.00")))
                .andExpect(content().string(containsString("Cash")))
                .andExpect(content().string(containsString("Card")))
                .andExpect(content().string(containsString("Mobile payment")))
                .andExpect(content().string(containsString("_csrf")))
                .andExpect(content().string(not(containsString("name=\"cardNumber\""))));
        assertFalse(stored().hasReceptionPaymentData());
    }

    @Test void loginThenPaymentThenCompletionProducesAReceiptVisibleToStaffAndCustomer() throws Exception {
        var result = mvc.perform(post("/login").with(csrf()).param("username", "staff@example.test").param("password", PASSWORD))
                .andExpect(redirectedUrl("/services")).andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session);
        mvc.perform(post(path() + "/reception-payment").session(session).with(csrf())
                        .param("method", "CARD").param("expectedAmount", "150.00")
                        .param("staffEmail", "admin@example.test").param("receptionPaidById", "999"))
                .andExpect(redirectedUrl(path()));
        Appointment paid = stored();
        assertEquals(new BigDecimal("0.00"), paid.getRemainingBalance());
        assertEquals(staff.getId(), paid.getReceptionPaidBy().getId());
        assertEquals(ReceptionPaymentMethod.CARD, paid.getReceptionPaymentMethod());
        assertEquals(now, paid.getReceptionPaidAt());
        mvc.perform(get(path()).session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString(paid.getReceptionPaymentReference())))
                .andExpect(content().string(containsString("Reception Staff")))
                .andExpect(content().string(containsString("Mark appointment completed")));
        mvc.perform(post(path() + "/complete").session(session).with(csrf())).andExpect(redirectedUrl(path()));
        assertEquals(AppointmentStatus.COMPLETED, stored().getStatus());
        assertEquals(now, stored().getCompletedAt());
        assertEquals(staff.getId(), stored().getCompletedBy().getId());
        mvc.perform(get("/appointments/mine").with(user("customer@example.test").roles("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Paid in full")))
                .andExpect(content().string(containsString("Completed")))
                .andExpect(content().string(containsString(paid.getReceptionPaymentReference())));
        mvc.perform(get("/staff/appointments").session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Demo reception payment recorded")));
    }

    @Test void administratorCanAlsoSettleAndComplete() throws Exception {
        mvc.perform(post(path() + "/reception-payment").with(csrf()).with(user("admin@example.test").roles("ADMIN"))
                .param("method", "MOBILE").param("expectedAmount", "150.00")).andExpect(redirectedUrl(path()));
        mvc.perform(post(path() + "/complete").with(csrf()).with(user("admin@example.test").roles("ADMIN")))
                .andExpect(redirectedUrl(path()));
        assertEquals(AppointmentStatus.COMPLETED, stored().getStatus());
        assertEquals("admin@example.test", accounts.findById(stored().getReceptionPaidBy().getId()).orElseThrow().getEmail());
    }

    @Test void customersAndAnonymousVisitorsCannotUseReceptionEndpoints() throws Exception {
        mvc.perform(get(path())).andExpect(redirectedUrl("/login"));
        mvc.perform(get(path()).with(user("customer@example.test").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(post(path() + "/reception-payment").with(csrf()).with(user("customer@example.test").roles("CUSTOMER"))
                        .param("method", "CASH").param("expectedAmount", "150.00").param("role", "STAFF"))
                .andExpect(status().isForbidden());
        mvc.perform(post(path() + "/complete").with(csrf()).with(user("customer@example.test").roles("CUSTOMER")))
                .andExpect(status().isForbidden());
        assertFalse(stored().hasReceptionPaymentData());
    }

    @Test void bothActionsRequireCsrf() throws Exception {
        mvc.perform(post(path() + "/reception-payment").with(user("staff@example.test").roles("STAFF"))
                .param("method", "CASH").param("expectedAmount", "150.00")).andExpect(status().isForbidden());
        mvc.perform(post(path() + "/complete").with(user("staff@example.test").roles("STAFF")))
                .andExpect(status().isForbidden());
        assertFalse(stored().hasReceptionPaymentData());
    }

    @Test void alteredBalanceInvalidMethodAndMissingFieldsCannotRecordPayment() throws Exception {
        mvc.perform(post(path() + "/reception-payment").with(csrf()).with(user("staff@example.test").roles("STAFF"))
                .param("method", "CASH").param("expectedAmount", "1.00")).andExpect(redirectedUrl(path()));
        mvc.perform(post(path() + "/reception-payment").with(csrf()).with(user("staff@example.test").roles("STAFF"))
                .param("method", "PAYPAL").param("expectedAmount", "150.00")).andExpect(status().isBadRequest());
        mvc.perform(post(path() + "/reception-payment").with(csrf()).with(user("staff@example.test").roles("STAFF")))
                .andExpect(status().isBadRequest());
        assertFalse(stored().hasReceptionPaymentData());
    }

    @Test void futureAppointmentOffersNoPaymentOrCompletionAndPostsAreRechecked() throws Exception {
        appointment.setStartTime(now.plus(Duration.ofDays(3)));
        appointment.setEndTime(appointment.getStartTime().plusSeconds(1800)); appointments.save(appointment);
        mvc.perform(get(path()).with(user("staff@example.test").roles("STAFF")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("after the scheduled end time")))
                .andExpect(content().string(not(containsString("Record simulated payment"))))
                .andExpect(content().string(not(containsString("Mark appointment completed"))));
        mvc.perform(post(path() + "/reception-payment").with(csrf()).with(user("staff@example.test").roles("STAFF"))
                .param("method", "CASH").param("expectedAmount", "150.00")).andExpect(redirectedUrl(path()));
        assertFalse(stored().hasReceptionPaymentData());
    }

    @Test void completionBeforeSettlementIsRejected() throws Exception {
        mvc.perform(post(path() + "/complete").with(csrf()).with(user("staff@example.test").roles("STAFF")))
                .andExpect(redirectedUrl(path()));
        assertEquals(AppointmentStatus.CONFIRMED, stored().getStatus()); assertNull(stored().getCompletedAt());
    }

    @Test void duplicatePaymentAndCompletionPreserveOriginalAudit() throws Exception {
        pay(); reception.complete(appointment.getId(), "staff@example.test");
        String ref = stored().getReceptionPaymentReference();
        when(clock.instant()).thenReturn(now.plusSeconds(60));
        mvc.perform(post(path() + "/reception-payment").with(csrf()).with(user("admin@example.test").roles("ADMIN"))
                .param("method", "CARD").param("expectedAmount", "150.00")).andExpect(redirectedUrl(path()));
        mvc.perform(post(path() + "/complete").with(csrf()).with(user("admin@example.test").roles("ADMIN")))
                .andExpect(redirectedUrl(path()));
        Appointment a = stored();
        assertEquals(ref, a.getReceptionPaymentReference()); assertEquals(now, a.getReceptionPaidAt());
        assertEquals(now, a.getCompletedAt()); assertEquals(staff.getId(), a.getCompletedBy().getId());
        assertEquals(ReceptionPaymentMethod.CASH, a.getReceptionPaymentMethod());
    }

    @Test void disabledStaffSessionCannotPerformNewReceptionWrites() throws Exception {
        staff.setEnabled(false); accounts.save(staff);
        mvc.perform(post(path() + "/reception-payment").with(csrf()).with(user("staff@example.test").roles("STAFF"))
                .param("method", "CASH").param("expectedAmount", "150.00")).andExpect(status().isForbidden());
        assertFalse(stored().hasReceptionPaymentData());
    }

    @Test void missingAppointmentReturns404() throws Exception {
        mvc.perform(get("/staff/appointments/999999999").with(user("staff@example.test").roles("STAFF")))
                .andExpect(status().isNotFound());
    }

    @Test void incompleteImportedReceiptShowsReviewMessageWithoutRenderingFailure() throws Exception {
        appointment.setReceptionPaymentReference("demo_reception_partial"); appointments.save(appointment);
        mvc.perform(get(path()).with(user("staff@example.test").roles("STAFF")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("needs review")));
        mvc.perform(get("/staff/appointments").with(user("staff@example.test").roles("STAFF")))
                .andExpect(status().isOk());
    }

    @Test void completionMakesNextBotoxReservationEligibleForReturningPrice() {
        assertFalse(appointments.hasCompletedBotox(customer.getId(), AppointmentStatus.COMPLETED, now));
        pay(); reception.complete(appointment.getId(), "staff@example.test");
        AppointmentForm form = new AppointmentForm();
        form.setCustomerName(customer.getName()); form.setEmail(customer.getEmail());
        form.setDate(LocalDate.now(ZoneId.of("Europe/Dublin")).plusDays(7)
                .with(TemporalAdjusters.nextOrSame(DayOfWeek.WEDNESDAY)));
        form.setTime(LocalTime.of(10, 0));
        Appointment next = booking.reserve(treatment.getId(), form, customer.getEmail());
        assertEquals(new BigDecimal("150.00"), next.getBookedPrice());
        assertEquals(new BigDecimal("37.50"), next.getDepositAmount());
        assertEquals(new BigDecimal("200.00"), stored().getBookedPrice());
    }

    @Test void concurrentSubmissionsRecordExactlyOnePayment() throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<String> request = () -> {
                start.await();
                return reception.record(appointment.getId(), "staff@example.test", ReceptionPaymentMethod.CARD, new BigDecimal("150.00"));
            };
            Future<String> first = workers.submit(request);
            Future<String> second = workers.submit(request);
            start.countDown();
            List<String> messages = List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
            assertEquals(1, messages.stream().filter(m -> m.contains("already recorded")).count());
            assertEquals(new BigDecimal("150.00"), stored().getReceptionAmount());
            assertEquals(new BigDecimal("0.00"), stored().getRemainingBalance());
        } finally {
            workers.shutdownNow();
        }
    }
}