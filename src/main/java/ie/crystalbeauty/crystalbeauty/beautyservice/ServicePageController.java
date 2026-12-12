package ie.crystalbeauty.crystalbeauty.beautyservice;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;

@Controller
public class ServicePageController {

    private final BeautyServiceService beautyServiceService;

    public ServicePageController(
            BeautyServiceService beautyServiceService) {
        this.beautyServiceService = beautyServiceService;
    }

    @GetMapping({"/", "/services"})
    public String showServices(Model model, Authentication authentication) {
        model.addAttribute("services", beautyServiceService.getServices());
        model.addAttribute("signedIn", authentication != null
                && !(authentication instanceof AnonymousAuthenticationToken));
        model.addAttribute("customer", hasRole(authentication, "CUSTOMER"));
        model.addAttribute("staff", hasRole(authentication, "STAFF") || hasRole(authentication, "ADMIN"));
        model.addAttribute("admin", hasRole(authentication, "ADMIN"));
        return "services/list";
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }
}