package ie.crystalbeauty.crystalbeauty.beautyservice;

import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class ServicePageController {
    private final BeautyServiceService beautyServiceService;

    public ServicePageController(BeautyServiceService beautyServiceService) {
        this.beautyServiceService = beautyServiceService;
    }

    @GetMapping("/")
    public String home() {
        return "home";
    }

    @GetMapping("/services")
    public String showServices(Model model) {
        List<BeautyService> services = beautyServiceService.getServices();
        model.addAttribute("services", services);
        model.addAttribute("categories", List.of(
                category("makeup", "Makeup", "From bridal mornings to your next occasion.",
                        "makeup-1.jpg", "makeup-2.jpg", services),
                category("lashes", "Lashes", "Find your finishing touch.",
                        "lashes-1.jpg", "lashes-2.jpg", services),
                category("skin", "Skin & facials", "Explore our facial and Botox appointments.",
                        "skin-2.jpg", "skin-1.jpg", services),
                category("brows", "Brows", "A little definition, your way.",
                        "brows.jpg", null, services),
                category("fillers", "Fillers", "View available filler appointments and prices.",
                        "fillers.jpg", null, services)));
        return "services/list";
    }

    private TreatmentCategory category(String id, String name, String description,
                                       String image, String secondImage, List<BeautyService> services) {
        return new TreatmentCategory(id, name, description, image, secondImage,
                services.stream().filter(service -> categoryOf(service.getName()).equals(id)).toList());
    }

    // Unknown treatment names remain visible in Skin & facials.
    private String categoryOf(String name) {
        String value = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (value.contains("filler")) return "fillers";
        if (value.contains("brow")) return "brows";
        if (value.contains("lash")) return "lashes";
        if (value.contains("makeup") || value.contains("make-up") || value.contains("make up")
                || value.contains("bridal") || value.contains("editorial") || value.contains("photoshoot")) return "makeup";
        return "skin";
    }

    public record TreatmentCategory(String id, String name, String description,
                                    String image, String secondImage, List<BeautyService> services) { }
}