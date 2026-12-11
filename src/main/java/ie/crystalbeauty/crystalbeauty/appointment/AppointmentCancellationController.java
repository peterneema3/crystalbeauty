package ie.crystalbeauty.crystalbeauty.appointment;

import ie.crystalbeauty.crystalbeauty.payment.DepositStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.ZoneId;

@Controller
@RequestMapping("/appointments/{id}/cancel")
public class AppointmentCancellationController {

    private final AppointmentCancellationService cancellations;

    public AppointmentCancellationController(
            AppointmentCancellationService cancellations) {

        this.cancellations = cancellations;
    }

    @GetMapping
    public String show(
            @PathVariable Long id,
            Principal principal,
            Model model,
            RedirectAttributes redirect) {

        try {
            var preview = cancellations.preview(id, principal.getName());

            model.addAttribute("cancellation", preview);
            model.addAttribute("appointment", preview.appointment());
            model.addAttribute("displayZone", ZoneId.of("Europe/Dublin"));

            return "appointments/cancel";

        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("cancellationMessage", e.getMessage());

            return "redirect:/appointments/mine";
        }
    }

    @PostMapping
    public String cancel(
            @PathVariable Long id,
            @RequestParam BigDecimal expectedRefundAmount,
            @RequestParam DepositStatus expectedDepositStatus,
            Principal principal,
            RedirectAttributes redirect) {

        try {
            var result = cancellations.cancel(
                    id,
                    principal.getName(),
                    expectedRefundAmount,
                    expectedDepositStatus);

            redirect.addFlashAttribute(
                    "cancellationMessage",
                    result.explanation());

            return "redirect:/appointments/mine";

        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("cancellationMessage", e.getMessage());

            return "redirect:/appointments/" + id + "/cancel";
        }
    }
}