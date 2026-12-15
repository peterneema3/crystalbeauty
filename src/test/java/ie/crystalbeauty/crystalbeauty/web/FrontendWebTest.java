package ie.crystalbeauty.crystalbeauty.web;

import ie.crystalbeauty.crystalbeauty.beautyservice.BeautyService;
import ie.crystalbeauty.crystalbeauty.beautyservice.BeautyServiceRepository;
import ie.crystalbeauty.crystalbeauty.beautyservice.ServicePageController.TreatmentCategory;
import ie.crystalbeauty.crystalbeauty.professional.Professional;
import ie.crystalbeauty.crystalbeauty.professional.ProfessionalRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
// Binary image responses must not be printed into the terminal on test failure.
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Transactional
class FrontendWebTest {
    @Autowired MockMvc mvc;
    @Autowired BeautyServiceRepository services;
    @Autowired ProfessionalRepository professionals;

    @Test void homepageAndAccountFormsArePublicAndRenderTheirSharedFrame() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(view().name("home"))
                .andExpect(content().string(containsString("/images/crystal-beauty-logo.webp")))
                .andExpect(content().string(containsString("/services#makeup")))
                .andExpect(content().string(containsString("Skip to content")));
        for (String page : List.of("/login", "/register")) {
            mvc.perform(get(page)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("name=\"_csrf\"")))
                    .andExpect(content().string(containsString("id=\"main-content\"")));
        }
    }

    @Test void allPublicDesignAssetsCanBeLoadedWithoutSigningIn() throws Exception {
        for (String file : List.of("makeup-1.jpg", "makeup-2.jpg", "lashes-1.jpg", "lashes-2.jpg",
                "skin-1.jpg", "skin-2.jpg", "brows.jpg", "fillers.jpg", "crystal-beauty-logo.webp")) {
            var response = mvc.perform(get("/images/" + file)).andReturn().getResponse();
            assertEquals(200, response.getStatus(),
                    "Cannot load public image: /images/" + file
                            + ". Check src/main/resources/static/images/" + file
                            + " (including its exact filename and extension). HTTP status");
        }
        assertEquals(200, mvc.perform(get("/css/style.css")).andReturn().getResponse().getStatus(),
                "Cannot load /css/style.css. Check src/main/resources/static/css/style.css. HTTP status");
        assertEquals(200, mvc.perform(get("/js/site.js")).andReturn().getResponse().getStatus(),
                "Cannot load /js/site.js. Check src/main/resources/static/js/site.js. HTTP status");
    }

    @Test void catalogueGroupsEveryTreatmentExactlyOnceIncludingUnknownNames() throws Exception {
        Professional professional = professionals.save(new Professional("Design test professional"));
        List<BeautyService> created = new ArrayList<>();
        for (String name : List.of("Bridal makeup", "Editorial / Photoshoot", "Wispy eyelashes",
                "BOTOX", "Facial", "Brow shaping", "Lip fillers", "New treatment")) {
            BeautyService service = new BeautyService();
            service.setName(name);
            service.setProfessional(professional);
            service.setDurationMinutes(60);
            service.setPrice(new BigDecimal("100.00"));
            created.add(services.save(service));
        }
        var result = mvc.perform(get("/services")).andExpect(status().isOk()).andReturn();
        @SuppressWarnings("unchecked")
        List<TreatmentCategory> categories = (List<TreatmentCategory>) result.getModelAndView().getModel().get("categories");
        List<Long> displayedIds = categories.stream().flatMap(category -> category.services().stream())
                .map(BeautyService::getId).toList();
        assertEquals(services.count(), displayedIds.size());
        assertEquals(displayedIds.size(), displayedIds.stream().distinct().count());
        assertTrue(categories.stream().filter(category -> category.id().equals("skin"))
                .flatMap(category -> category.services().stream()).anyMatch(service -> service.getName().equals("New treatment")));
        for (BeautyService service : created) {
            assertTrue(result.getResponse().getContentAsString().contains("/appointments/new?serviceId=" + service.getId()));
        }
    }

    @Test void sharedNavigationShowsTheLinksForEachRole() throws Exception {
        mvc.perform(get("/")).andExpect(content().string(not(containsString("href=\"/admin/users\""))))
                .andExpect(content().string(not(containsString("href=\"/appointments/mine\""))));
        mvc.perform(get("/login").with(user("customer@example.test").roles("CUSTOMER")))
                .andExpect(content().string(containsString("href=\"/appointments/mine\"")))
                .andExpect(content().string(not(containsString("href=\"/admin/users\""))));
        mvc.perform(get("/").with(user("staff@example.test").roles("STAFF")))
                .andExpect(content().string(containsString("href=\"/staff/appointments\"")))
                .andExpect(content().string(not(containsString("href=\"/admin/users\""))));
        mvc.perform(get("/").with(user("admin@example.test").roles("ADMIN")))
                .andExpect(content().string(containsString("href=\"/admin/users\"")))
                .andExpect(content().string(containsString("href=\"/admin/treatments\"")));
    }

    @Test void signOutInTheSharedHeaderRemainsAPostWithCsrfProtection() throws Exception {
        mvc.perform(get("/services").with(user("customer@example.test").roles("CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("action=\"/logout\" method=\"post\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }
}