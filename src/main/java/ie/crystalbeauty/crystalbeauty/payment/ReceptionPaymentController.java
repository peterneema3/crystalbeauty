package ie.crystalbeauty.crystalbeauty.payment;

import ie.crystalbeauty.crystalbeauty.appointment.StaffAppointmentService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.ZoneId;

@Controller
@RequestMapping("/staff/appointments/{id}")
public class ReceptionPaymentController {
    private final StaffAppointmentService appointments;
    private final ReceptionPaymentService payments;

    public ReceptionPaymentController(StaffAppointmentService appointments, ReceptionPaymentService payments) {
        this.appointments = appointments;
        this.payments = payments;
    }

    @GetMapping
    public String show(@PathVariable Long id, Model model) {
        model.addAttribute("appointment", appointments.get(id));
        model.addAttribute("methods", ReceptionPaymentMethod.values());
        model.addAttribute("displayZone", ZoneId.of("Europe/Dublin"));
        return "staff/reception-payment";
    }

    @PostMapping("/reception-payment")
    public String record(@PathVariable Long id, @RequestParam ReceptionPaymentMethod method,
                         @RequestParam BigDecimal expectedAmount, Principal principal, RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("receptionMessage", payments.record(id, principal.getName(), method, expectedAmount));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("receptionMessage", e.getMessage());
        }
        return "redirect:/staff/appointments/" + id;
    }

    @PostMapping("/complete")
    public String complete(@PathVariable Long id, Principal principal, RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("receptionMessage", payments.complete(id, principal.getName()));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("receptionMessage", e.getMessage());
        }
        return "redirect:/staff/appointments/" + id;
    }
}