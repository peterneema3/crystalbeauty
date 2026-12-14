package ie.crystalbeauty.crystalbeauty.beautyservice;

import ie.crystalbeauty.crystalbeauty.account.*;
import ie.crystalbeauty.crystalbeauty.appointment.*;
import ie.crystalbeauty.crystalbeauty.payment.DepositStatus;
import ie.crystalbeauty.crystalbeauty.professional.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.web.servlet.MockMvc;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.concurrent.*;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AdminTreatmentWebTest {
    @Autowired MockMvc mvc;
    @Autowired AdminTreatmentService management;
    @Autowired BeautyServiceRepository treatments;
    @Autowired ProfessionalRepository professionals;
    @Autowired AppointmentRepository appointments;
    @Autowired CustomerAccountRepository accounts;
    @Autowired AppointmentService booking;
    @Autowired DataSource dataSource;
    CustomerAccount administrator;
    CustomerAccount customer;
    BeautyService treatment;

    @BeforeEach void setup() {
        appointments.deleteAll(); treatments.deleteAll(); professionals.deleteAll(); accounts.deleteAll();
        administrator = accounts.save(new CustomerAccount("Admin", "admin@example.test", "unused", AccountRole.ADMIN));
        accounts.save(new CustomerAccount("Staff", "staff@example.test", "unused", AccountRole.STAFF));
        customer = accounts.save(new CustomerAccount("Customer", "customer@example.test", "unused"));
        Professional p = professionals.save(new Professional("Professional"));
        BeautyService service = new BeautyService();
        service.setName("Unused treatment"); service.setPrice(new BigDecimal("40.00"));
        service.setProfessional(p); service.setDurationMinutes(30);
        treatment = treatments.save(service);
    }

    String path() { return "/admin/treatments/" + treatment.getId() + "/delete"; }

    void addHistory(AppointmentStatus status) {
        Appointment a = new Appointment();
        a.setCustomerAccount(customer); a.setCustomerName(customer.getName()); a.setEmail(customer.getEmail());
        a.setBeautyService(treatment); a.setProfessional(treatment.getProfessional());
        a.setStartTime(Instant.now().minusSeconds(7200)); a.setEndTime(Instant.now().minusSeconds(3600));
        a.setStatus(status); a.setDepositStatus(DepositStatus.UNPAID);
        appointments.save(a);
    }

    @Test void onlyAdministratorsCanOpenManagementAndDeletionReview() throws Exception {
        mvc.perform(get("/admin/treatments")).andExpect(redirectedUrl("/login"));
        for (String role : List.of("CUSTOMER", "STAFF")) {
            mvc.perform(get("/admin/treatments").with(user("person@example.test").roles(role))).andExpect(status().isForbidden());
            mvc.perform(get(path()).with(user("person@example.test").roles(role))).andExpect(status().isForbidden());
        }
        mvc.perform(get("/admin/treatments").with(user("admin@example.test").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Unused treatment")));
    }

    @Test void reviewIsReadOnlyAndIncludesConfirmationAndCsrf() throws Exception {
        mvc.perform(get(path()).with(user("admin@example.test").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Delete treatment")))
                .andExpect(content().string(containsString("name=\"confirmed\"")))
                .andExpect(content().string(containsString("_csrf")));
        assertTrue(treatments.existsById(treatment.getId()));
    }

    @Test void confirmedPostDeletesUnusedTreatmentAndItDisappearsFromCatalogue() throws Exception {
        mvc.perform(post(path()).with(csrf()).with(user("admin@example.test").roles("ADMIN")).param("confirmed", "true"))
                .andExpect(redirectedUrl("/admin/treatments"));
        assertFalse(treatments.existsById(treatment.getId()));
        assertEquals(1, professionals.count());
        assertEquals(3, accounts.count());
        mvc.perform(get("/services")).andExpect(content().string(not(containsString("Unused treatment"))));
    }

    @Test void checkboxIsRequiredOnTheServer() throws Exception {
        mvc.perform(post(path()).with(csrf()).with(user("admin@example.test").roles("ADMIN")))
                .andExpect(redirectedUrl("/admin/treatments"));
        assertTrue(treatments.existsById(treatment.getId()));
    }

    @Test void deletionRequiresCsrf() throws Exception {
        mvc.perform(post(path()).with(user("admin@example.test").roles("ADMIN")).param("confirmed", "true"))
                .andExpect(status().isForbidden());
        assertTrue(treatments.existsById(treatment.getId()));
    }

    @Test void customerAndStaffCannotDeleteEvenWithCsrf() throws Exception {
        for (String role : List.of("CUSTOMER", "STAFF")) {
            mvc.perform(post(path()).with(csrf()).with(user("person@example.test").roles(role)).param("confirmed", "true"))
                    .andExpect(status().isForbidden());
        }
        assertTrue(treatments.existsById(treatment.getId()));
    }

    @Test void disabledAdministratorCannotUseAnOldSessionToDelete() throws Exception {
        administrator.setEnabled(false); accounts.save(administrator);
        mvc.perform(post(path()).with(csrf()).with(user("admin@example.test").roles("ADMIN")).param("confirmed", "true"))
                .andExpect(status().isForbidden());
        assertTrue(treatments.existsById(treatment.getId()));
    }

    @Test void confirmedBookingHistoryPreventsDeletion() throws Exception {
        addHistory(AppointmentStatus.CONFIRMED);
        mvc.perform(post(path()).with(csrf()).with(user("admin@example.test").roles("ADMIN")).param("confirmed", "true"))
                .andExpect(redirectedUrl("/admin/treatments"));
        assertTrue(treatments.existsById(treatment.getId())); assertEquals(1, appointments.count());
    }

    @Test void cancelledBookingHistoryAlsoPreventsDeletion() throws Exception {
        addHistory(AppointmentStatus.CANCELLED);
        mvc.perform(get(path()).with(user("admin@example.test").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("cannot be deleted")))
                .andExpect(content().string(not(containsString("name=\"confirmed\""))));
        mvc.perform(post(path()).with(csrf()).with(user("admin@example.test").roles("ADMIN")).param("confirmed", "true"))
                .andExpect(redirectedUrl("/admin/treatments"));
        assertTrue(treatments.existsById(treatment.getId())); assertEquals(1, appointments.count());
    }

    @Test void completedBookingHistoryPreventsDeletion() {
        addHistory(AppointmentStatus.COMPLETED);
        assertThrows(IllegalArgumentException.class,
                () -> management.deleteUnused(treatment.getId(), "admin@example.test", true));
        assertTrue(treatments.existsById(treatment.getId())); assertEquals(1, appointments.count());
    }

    @Test void repeatedDeletionIsHarmlessAndMissingReviewReturns404() throws Exception {
        assertTrue(management.deleteUnused(treatment.getId(), "admin@example.test", true));
        assertFalse(management.deleteUnused(treatment.getId(), "admin@example.test", true));
        mvc.perform(get(path()).with(user("admin@example.test").roles("ADMIN"))).andExpect(status().isNotFound());
    }

    @Test void navigationExposesManagementOnlyToAdministrators() throws Exception {
        mvc.perform(get("/services").with(user("admin@example.test").roles("ADMIN")))
                .andExpect(content().string(containsString("href=\"/admin/treatments\"")));
        mvc.perform(get("/services").with(user("staff@example.test").roles("STAFF")))
                .andExpect(content().string(not(containsString("href=\"/admin/treatments\""))));
    }

    @Test void seedCreatesFreshCatalogueWithoutAccountsAndDoesNotOverwriteOnRerun() {
        treatments.deleteAll(); professionals.deleteAll();
        var seed = new ResourceDatabasePopulator(new FileSystemResource("db/seed-demo.sql"));
        seed.execute(dataSource);
        assertEquals(3, professionals.count()); assertEquals(8, treatments.count()); assertEquals(3, accounts.count());
        BeautyService botox = treatments.findAll().stream().filter(s -> s.getName().equals("Botox")).findFirst().orElseThrow();
        botox.setPrice(new BigDecimal("251.00")); treatments.save(botox);
        seed.execute(dataSource);
        assertEquals(8, treatments.count());
        assertEquals(new BigDecimal("251.00"), treatments.findById(botox.getId()).orElseThrow().getPrice());
    }

    @Test void deleteDemoSqlAddsOnlyOneUnusedTreatmentOnRepeatedRuns() {
        var seed = new ResourceDatabasePopulator(new FileSystemResource("db/add-delete-demo.sql"));
        seed.execute(dataSource); seed.execute(dataSource);
        assertEquals(2, treatments.count()); assertEquals(1, professionals.count()); assertEquals(3, accounts.count());
    }

    @Test void simultaneousBookingAndDeletionPreserveReferentialIntegrity() throws Exception {
        AppointmentForm form = new AppointmentForm();
        form.setCustomerName(customer.getName()); form.setEmail(customer.getEmail());
        form.setDate(LocalDate.now(ZoneId.of("Europe/Dublin")).plusDays(7)
                .with(TemporalAdjusters.nextOrSame(DayOfWeek.WEDNESDAY)));
        form.setTime(LocalTime.of(10, 0));
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> deletion = workers.submit(() -> {
                start.await();
                try { return management.deleteUnused(treatment.getId(), "admin@example.test", true); }
                catch (IllegalArgumentException expected) { return false; }
            });
            Future<Boolean> reservation = workers.submit(() -> {
                start.await();
                try { booking.reserve(treatment.getId(), form, customer.getEmail()); return true; }
                catch (IllegalArgumentException expected) { return false; }
            });
            start.countDown();
            boolean deleted = deletion.get(15, TimeUnit.SECONDS);
            boolean booked = reservation.get(15, TimeUnit.SECONDS);
            assertNotEquals(deleted, booked);
            assertEquals(booked ? 1 : 0, appointments.count());
            assertEquals(!deleted, treatments.existsById(treatment.getId()));
        } finally { workers.shutdownNow(); }
    }
}