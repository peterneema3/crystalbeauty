package ie.crystalbeauty.crystalbeauty.account;

import ie.crystalbeauty.crystalbeauty.appointment.*;
import ie.crystalbeauty.crystalbeauty.beautyservice.*;
import ie.crystalbeauty.crystalbeauty.payment.DepositStatus;
import ie.crystalbeauty.crystalbeauty.professional.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class StaffAccessWebTest {
    private static final String PASSWORD = "SchoolDemoPass!2026";
    private static final String HASH = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode(PASSWORD);
    @Autowired MockMvc mvc;
    @Autowired
    CustomerAccountRepository accounts;
    @Autowired
    CustomerAccountService customers;
    @Autowired
    AdminAccountService administrators;
    @Autowired AppointmentRepository appointments;
    @Autowired BeautyServiceRepository services;
    @Autowired ProfessionalRepository professionals;
    @Autowired PasswordEncoder passwords;
    CustomerAccount customer;
    CustomerAccount staff;
    CustomerAccount admin;

    @BeforeEach void setup() {
        appointments.deleteAll();
        services.deleteAll();
        professionals.deleteAll();
        accounts.deleteAll();
        customer = accounts.save(new CustomerAccount("Alice", "alice@example.test", HASH));
        accounts.save(new CustomerAccount("Bob", "bob@example.test", HASH));
        staff = accounts.save(new CustomerAccount("Reception", "staff@example.test", HASH, AccountRole.STAFF));
        admin = accounts.save(new CustomerAccount("Admin", "admin@example.test", HASH, AccountRole.ADMIN));
    }

    @Test void existingCustomerConstructorStillCreatesAnEnabledCustomerAndKeepsHash() {
        CustomerAccount stored = accounts.findById(customer.getId()).orElseThrow();
        assertEquals(AccountRole.CUSTOMER, stored.getRole());
        assertTrue(stored.isEnabled());
        assertEquals(HASH, stored.getPasswordHash());
        assertTrue(passwords.matches(PASSWORD, stored.getPasswordHash()));
    }

    @Test void allThreeRolesCanLogInWithTheirStoredRole() throws Exception {
        for (String[] login : List.of(new String[]{"alice@example.test", "CUSTOMER"},
                new String[]{"staff@example.test", "STAFF"}, new String[]{"admin@example.test", "ADMIN"})) {
            mvc.perform(post("/login").with(csrf()).param("username", login[0]).param("password", PASSWORD))
                    .andExpect(redirectedUrl("/services")).andExpect(authenticated().withRoles(login[1]));
        }
    }

    @Test void publicRegistrationCannotChooseAdminRoleOrEnabledFlag() throws Exception {
        mvc.perform(post("/register").with(csrf()).param("name", "New Customer")
                        .param("email", "new@example.test").param("password", PASSWORD).param("confirmPassword", PASSWORD)
                        .param("role", "ADMIN").param("enabled", "false"))
                .andExpect(redirectedUrl("/login?registered"));
        CustomerAccount created = accounts.findByEmail("new@example.test").orElseThrow();
        assertEquals(AccountRole.CUSTOMER, created.getRole());
        assertTrue(created.isEnabled());
        assertNotEquals(PASSWORD, created.getPasswordHash());
    }

    @Test void anonymousVisitorsAreSentToLoginForBothProtectedAreas() throws Exception {
        mvc.perform(get("/admin/users")).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/staff/appointments")).andExpect(redirectedUrl("/login"));
    }

    @Test void customerCannotReadStaffOrAdminPagesOrCreateStaff() throws Exception {
        mvc.perform(get("/admin/users").with(user("alice@example.test").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get("/staff/appointments").with(user("alice@example.test").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(post("/admin/users/staff").with(csrf()).with(user("alice@example.test").roles("CUSTOMER"))
                .param("name", "Intruder").param("email", "intruder@example.test")
                .param("password", PASSWORD).param("confirmPassword", PASSWORD)).andExpect(status().isForbidden());
        assertTrue(accounts.findByEmail("intruder@example.test").isEmpty());
    }

    @Test void staffCanReadReceptionButCannotManageAccountsOrUseCustomerRoutes() throws Exception {
        mvc.perform(get("/staff/appointments").with(user("staff@example.test").roles("STAFF")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("There are no appointments yet")));
        mvc.perform(get("/admin/users").with(user("staff@example.test").roles("STAFF"))).andExpect(status().isForbidden());
        mvc.perform(get("/appointments/mine").with(user("staff@example.test").roles("STAFF"))).andExpect(status().isForbidden());
        mvc.perform(post("/admin/users/" + customer.getId() + "/enabled").with(csrf())
                        .with(user("staff@example.test").roles("STAFF")).param("enabled", "false"))
                .andExpect(status().isForbidden());
        assertTrue(accounts.findById(customer.getId()).orElseThrow().isEnabled());
    }

    @Test void administratorCanOpenBothAreasWithoutSeeingPasswordHashes() throws Exception {
        mvc.perform(get("/admin/users").with(user("admin@example.test").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Create a staff account")))
                .andExpect(content().string(not(containsString(HASH))))
                .andExpect(content().string(not(containsString(PASSWORD))))
                .andExpect(content().string(containsString("_csrf")));
        mvc.perform(get("/staff/appointments").with(user("admin@example.test").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test void adminCreatesStaffAndExtraRoleParameterCannotCreateAnotherAdmin() throws Exception {
        mvc.perform(post("/admin/users/staff").with(csrf()).with(user("admin@example.test").roles("ADMIN"))
                        .param("name", " New Staff ").param("email", "NEW.STAFF@example.test")
                        .param("password", PASSWORD).param("confirmPassword", PASSWORD).param("role", "ADMIN"))
                .andExpect(redirectedUrl("/admin/users"));
        CustomerAccount created = accounts.findByEmail("new.staff@example.test").orElseThrow();
        assertEquals(AccountRole.STAFF, created.getRole());
        assertEquals("New Staff", created.getName());
        assertTrue(passwords.matches(PASSWORD, created.getPasswordHash()));
        mvc.perform(post("/login").with(csrf()).param("username", "new.staff@example.test").param("password", PASSWORD))
                .andExpect(authenticated().withRoles("STAFF"));
    }

    @Test void creatingStaffRequiresCsrfEvenForAdministrator() throws Exception {
        mvc.perform(post("/admin/users/staff").with(user("admin@example.test").roles("ADMIN"))
                .param("name", "Staff").param("email", "new.staff@example.test")
                .param("password", PASSWORD).param("confirmPassword", PASSWORD)).andExpect(status().isForbidden());
        assertTrue(accounts.findByEmail("new.staff@example.test").isEmpty());
    }

    @Test void invalidStaffDetailsAndMismatchedPasswordsDoNotCreateAccounts() throws Exception {
        mvc.perform(post("/admin/users/staff").with(csrf()).with(user("admin@example.test").roles("ADMIN"))
                        .param("name", "").param("email", "not-email").param("password", "short")
                        .param("confirmPassword", "different"))
                .andExpect(status().isOk()).andExpect(model().attributeHasErrors("staffForm"))
                .andExpect(content().string(not(containsString("value=\"short\""))));
        mvc.perform(post("/admin/users/staff").with(csrf()).with(user("admin@example.test").roles("ADMIN"))
                        .param("name", "Staff").param("email", "mismatch@example.test").param("password", PASSWORD)
                        .param("confirmPassword", "AnotherPassword!2026"))
                .andExpect(status().isOk()).andExpect(model().attributeHasFieldErrors("staffForm", "confirmPassword"));
        assertEquals(4, accounts.count());
    }

    @Test void duplicateEmailDoesNotOverwriteExistingAccountOrPassword() throws Exception {
        mvc.perform(post("/admin/users/staff").with(csrf()).with(user("admin@example.test").roles("ADMIN"))
                        .param("name", "Replacement").param("email", "ALICE@example.test")
                        .param("password", "DifferentPassword!2026").param("confirmPassword", "DifferentPassword!2026"))
                .andExpect(status().isOk()).andExpect(model().attributeHasErrors("staffForm"));
        CustomerAccount stored = accounts.findById(customer.getId()).orElseThrow();
        assertEquals(HASH, stored.getPasswordHash());
        assertEquals(AccountRole.CUSTOMER, stored.getRole());
        assertEquals(4, accounts.count());
    }

    @Test void disabledCustomerCannotStartNewLoginAndCanLogInAfterReenabled() throws Exception {
        mvc.perform(post("/admin/users/" + customer.getId() + "/enabled").with(csrf())
                        .with(user("admin@example.test").roles("ADMIN")).param("enabled", "false"))
                .andExpect(redirectedUrl("/admin/users"));
        mvc.perform(post("/login").with(csrf()).param("username", "alice@example.test").param("password", PASSWORD))
                .andExpect(redirectedUrl("/login?error")).andExpect(unauthenticated());
        mvc.perform(post("/admin/users/" + customer.getId() + "/enabled").with(csrf())
                        .with(user("admin@example.test").roles("ADMIN")).param("enabled", "true"))
                .andExpect(redirectedUrl("/admin/users"));
        mvc.perform(post("/login").with(csrf()).param("username", "alice@example.test").param("password", PASSWORD))
                .andExpect(authenticated().withRoles("CUSTOMER"));
    }

    @Test void disabledStaffCannotStartNewLogin() throws Exception {
        administrators.setEnabled(staff.getId(), false);
        mvc.perform(post("/login").with(csrf()).param("username", "staff@example.test").param("password", PASSWORD))
                .andExpect(redirectedUrl("/login?error")).andExpect(unauthenticated());
        assertFalse(customers.loadUserByUsername("staff@example.test").isEnabled());
    }

    @Test void administratorCannotDisableAdministratorIncludingSelf() throws Exception {
        mvc.perform(post("/admin/users/" + admin.getId() + "/enabled").with(csrf())
                        .with(user("admin@example.test").roles("ADMIN")).param("enabled", "false"))
                .andExpect(redirectedUrl("/admin/users"));
        assertTrue(accounts.findById(admin.getId()).orElseThrow().isEnabled());
    }

    @Test void changingEnabledRequiresCsrfAndAMissingAccountReturns404() throws Exception {
        mvc.perform(post("/admin/users/" + customer.getId() + "/enabled")
                        .with(user("admin@example.test").roles("ADMIN")).param("enabled", "false"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/users/999999999/enabled").with(csrf())
                        .with(user("admin@example.test").roles("ADMIN")).param("enabled", "false"))
                .andExpect(status().isNotFound());
        assertTrue(accounts.findById(customer.getId()).orElseThrow().isEnabled());
    }

    @Test void disablingBlocksNewLoginsButDoesNotRevokeAnExistingSession() throws Exception {
        var result = mvc.perform(post("/login").with(csrf()).param("username", "alice@example.test").param("password", PASSWORD))
                .andExpect(authenticated()).andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        administrators.setEnabled(customer.getId(), false);
        mvc.perform(get("/appointments/mine").session(session)).andExpect(status().isOk());
        mvc.perform(post("/logout").session(session).with(csrf())).andExpect(redirectedUrl("/login?logout"));
        mvc.perform(post("/login").with(csrf()).param("username", "alice@example.test").param("password", PASSWORD))
                .andExpect(unauthenticated());
    }

    @Test void serviceNavigationShowsOnlyLinksForCurrentRole() throws Exception {
        mvc.perform(get("/services"))
                .andExpect(content().string(containsString("href=\"/register\"")))
                .andExpect(content().string(not(containsString("href=\"/admin/users\""))))
                .andExpect(content().string(not(containsString("href=\"/appointments/mine\""))));
        mvc.perform(get("/services").with(user("alice@example.test").roles("CUSTOMER")))
                .andExpect(content().string(containsString("href=\"/appointments/mine\"")))
                .andExpect(content().string(not(containsString("href=\"/staff/appointments\""))))
                .andExpect(content().string(not(containsString("href=\"/admin/users\""))));
        mvc.perform(get("/services").with(user("staff@example.test").roles("STAFF")))
                .andExpect(content().string(containsString("href=\"/staff/appointments\"")))
                .andExpect(content().string(not(containsString("href=\"/admin/users\""))))
                .andExpect(content().string(not(containsString("href=\"/appointments/mine\""))));
        mvc.perform(get("/services").with(user("admin@example.test").roles("ADMIN")))
                .andExpect(content().string(containsString("href=\"/admin/users\"")))
                .andExpect(content().string(containsString("href=\"/staff/appointments\"")));
    }

    @Test void receptionListsDifferentCustomersAndRefundsWithEscapedText() throws Exception {
        Professional p = professionals.save(new Professional("Professional"));
        BeautyService service = new BeautyService();
        service.setName("Treatment"); service.setPrice(new BigDecimal("100.00"));
        service.setDurationMinutes(30); service.setProfessional(p); services.save(service);
        for (String email : List.of("alice@example.test", "bob@example.test")) {
            Appointment a = new Appointment();
            a.setCustomerAccount(accounts.findByEmail(email).orElseThrow());
            a.setCustomerName("<script>alert('x')</script>"); a.setEmail(email);
            a.setBeautyService(service); a.setProfessional(p);
            a.setStartTime(Instant.now().plus(Duration.ofDays(3)));
            a.setEndTime(a.getStartTime().plusSeconds(1800));
            a.setStatus(AppointmentStatus.CANCELLED); a.setDepositStatus(DepositStatus.REFUNDED);
            a.setBookedPrice(new BigDecimal("100.00")); a.setDepositAmount(new BigDecimal("25.00"));
            a.setRefundAmount(new BigDecimal("25.00")); appointments.save(a);
        }
        mvc.perform(get("/staff/appointments").with(user("staff@example.test").roles("STAFF")))
                .andExpect(status().isOk()).andExpect(content().string(containsString("alice@example.test")))
                .andExpect(content().string(containsString("bob@example.test")))
                .andExpect(content().string(containsString("Demo deposit refunded")))
                .andExpect(content().string(containsString("No further balance is due")))
                .andExpect(content().string(containsString("&lt;script&gt;")))
                .andExpect(content().string(not(containsString("<script>"))));
    }

    @Test void accountPaginationDoesNotHideTheNextPage() throws Exception {
        accounts.saveAll(IntStream.range(0, 20).mapToObj(i -> new CustomerAccount(
                "Extra " + i, "extra" + i + "@example.test", HASH)).toList());
        mvc.perform(get("/admin/users").with(user("admin@example.test").roles("ADMIN")))
                .andExpect(content().string(containsString("Next")));
        mvc.perform(get("/admin/users?page=1").with(user("admin@example.test").roles("ADMIN")))
                .andExpect(content().string(containsString("extra19@example.test")))
                .andExpect(content().string(containsString("Previous")));
    }

    @Test void bootstrapDoesNotResetExistingAdministratorPassword() {
        administrators.createInitialAdministrator("replacement@example.test", "NewAdminPassword!2026");
        assertEquals(4, accounts.count());
        assertEquals(HASH, accounts.findById(admin.getId()).orElseThrow().getPasswordHash());
        assertTrue(accounts.findByEmail("replacement@example.test").isEmpty());
    }

    @Test void bootstrapCreatesFirstAdministratorWithHashedPassword() {
        accounts.deleteById(admin.getId());
        administrators.createInitialAdministrator("FIRST.ADMIN@example.test", PASSWORD);
        CustomerAccount created = accounts.findByEmail("first.admin@example.test").orElseThrow();
        assertEquals(AccountRole.ADMIN, created.getRole());
        assertTrue(created.isEnabled());
        assertNotEquals(PASSWORD, created.getPasswordHash());
        assertTrue(passwords.matches(PASSWORD, created.getPasswordHash()));
    }

    @Test void bootstrapCannotPromoteAnExistingCustomerOrUseInvalidDetails() {
        accounts.deleteById(admin.getId());
        assertThrows(IllegalArgumentException.class,
                () -> administrators.createInitialAdministrator("alice@example.test", PASSWORD));
        assertEquals(AccountRole.CUSTOMER, accounts.findById(customer.getId()).orElseThrow().getRole());
        assertThrows(IllegalArgumentException.class,
                () -> administrators.createInitialAdministrator("invalid", "short"));
        assertFalse(administrators.hasAdministrator());
    }

    @Test void disabledAdministratorStillPreventsBootstrapFromCreatingAnother() {
        admin.setEnabled(false); accounts.save(admin);
        administrators.createInitialAdministrator("another@example.test", PASSWORD);
        assertEquals(4, accounts.count());
        assertTrue(accounts.findByEmail("another@example.test").isEmpty());
    }
}