package ie.crystalbeauty.crystalbeauty.account;

import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/admin/users")
public class AdminAccountController {
    private final AdminAccountService accounts;

    public AdminAccountController(AdminAccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    public String list(@RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("accounts", accounts.list(page));
        model.addAttribute("staffForm", new RegistrationForm());
        return "admin/users";
    }

    @PostMapping("/staff")
    public String createStaff(@Valid @ModelAttribute("staffForm") RegistrationForm form,
                              BindingResult errors, Model model, RedirectAttributes redirect) {
        if (!errors.hasFieldErrors("password")
                && !form.getPassword().equals(form.getConfirmPassword())) {
            errors.rejectValue("confirmPassword", "password.mismatch", "Passwords must match");
        }
        if (!errors.hasErrors()) {
            try {
                accounts.createStaff(form);
                redirect.addFlashAttribute("accountMessage", "Staff account created. The staff member can now sign in.");
                return "redirect:/admin/users";
            } catch (IllegalArgumentException | DataIntegrityViolationException e) {
                errors.reject("account.create", "Unable to create the account. Check the details and use an email that is not already registered.");
            }
        }
        // Do not redisplay submitted passwords in the rendered page.
        form.setPassword(null);
        form.setConfirmPassword(null);
        model.addAttribute("accounts", accounts.list(0));
        return "admin/users";
    }

    @PostMapping("/{id}/enabled")
    public String setEnabled(@PathVariable Long id, @RequestParam boolean enabled,
                             RedirectAttributes redirect) {
        try {
            accounts.setEnabled(id, enabled);
            redirect.addFlashAttribute("accountMessage", enabled
                    ? "Account enabled. New sign-ins are allowed."
                    : "Account disabled. New sign-ins are blocked.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("accountMessage", e.getMessage());
        }
        return "redirect:/admin/users";
    }
}