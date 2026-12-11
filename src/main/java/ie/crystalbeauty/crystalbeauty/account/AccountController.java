package ie.crystalbeauty.crystalbeauty.account;

import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;

@Controller
public class AccountController {

    private final CustomerAccountService accountService;

    public AccountController(CustomerAccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/register")
    public String showRegistration(Model model) {
        model.addAttribute("registrationForm", new RegistrationForm());
        return "account/register";
    }

    @PostMapping("/register")
    public String register(
            @Valid @ModelAttribute("registrationForm") RegistrationForm form,
            BindingResult bindingResult) {

        if (!bindingResult.hasFieldErrors("password")
                && !form.getPassword().equals(form.getConfirmPassword())) {
            bindingResult.rejectValue(
                    "confirmPassword",
                    "password.mismatch",
                    "Passwords must match");
        }

        if (bindingResult.hasErrors()) {
            return "account/register";
        }

        try {
            accountService.register(form);
        } catch (DataIntegrityViolationException exception) {
            bindingResult.reject(
                    "registration.failed",
                    "Unable to register with these details. "
                            + "If you already have an account, please sign in.");
            return "account/register";
        }

        return "redirect:/login?registered";
    }

    @GetMapping("/login")
    public String showLogin() {
        return "account/login";
    }
}