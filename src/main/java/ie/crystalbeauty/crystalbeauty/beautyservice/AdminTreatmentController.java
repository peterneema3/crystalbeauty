package ie.crystalbeauty.crystalbeauty.beautyservice;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;

@Controller
@RequestMapping("/admin/treatments")
public class AdminTreatmentController {
    private final AdminTreatmentService treatments;

    public AdminTreatmentController(AdminTreatmentService treatments) {
        this.treatments = treatments;
    }

    @GetMapping
    public String list(@RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("treatments", treatments.list(page));
        return "admin/treatments";
    }

    @GetMapping("/{id}/delete")
    public String confirm(@PathVariable Long id, Model model) {
        model.addAttribute("treatment", treatments.preview(id));
        return "admin/delete-treatment";
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean confirmed,
                         Principal principal, RedirectAttributes redirect) {
        try {
            boolean deleted = treatments.deleteUnused(id, principal.getName(), confirmed);
            redirect.addFlashAttribute("treatmentMessage", deleted
                    ? "Unused treatment deleted. Appointment history has been preserved."
                    : "This treatment has already been deleted.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("treatmentMessage", e.getMessage());
        } catch (DataIntegrityViolationException e) {
            redirect.addFlashAttribute("treatmentMessage", "The treatment is used by another record and was not deleted. Refresh the list.");
        }
        return "redirect:/admin/treatments";
    }
}