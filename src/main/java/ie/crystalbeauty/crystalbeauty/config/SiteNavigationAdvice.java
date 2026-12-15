package ie.crystalbeauty.crystalbeauty.config;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class SiteNavigationAdvice {
    @ModelAttribute
    public void addNavigation(Model model, Authentication authentication) {
        boolean signedIn = authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
        model.addAttribute("signedIn", signedIn);
        model.addAttribute("customer", signedIn && hasRole(authentication, "CUSTOMER"));
        model.addAttribute("staff", signedIn && (hasRole(authentication, "STAFF") || hasRole(authentication, "ADMIN")));
        model.addAttribute("admin", signedIn && hasRole(authentication, "ADMIN"));
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_" + role));
    }
}