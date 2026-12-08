package ie.crystalbeauty.crystalbeauty.payment;

import ie.crystalbeauty.crystalbeauty.appointment.Appointment;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.security.Principal;
import java.time.ZoneId;

@Controller
@RequestMapping("/appointments/{id}/deposit/demo")
public class DemoCheckoutController {
    private final AppointmentPaymentService payments;

    public DemoCheckoutController(AppointmentPaymentService payments) {
        this.payments = payments;
    }

    @GetMapping
    public String show(@PathVariable Long id, Principal principal,
                       Model model, RedirectAttributes redirect) {
        try {
            Appointment appointment = payments.getDemoCheckout(id, principal.getName());
            model.addAttribute("appointment", appointment);
            model.addAttribute("canPay", payments.canPay(appointment));
            model.addAttribute("displayZone", ZoneId.of("Europe/Dublin"));
            return "payments/demo-checkout";
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("paymentMessage", e.getMessage());
            return "redirect:/appointments/mine";
        }
    }

    @PostMapping("/submit")
    public String submit(@PathVariable Long id, @RequestParam DemoPaymentOutcome outcome,
                         Principal principal, RedirectAttributes redirect) {
        try {
            String message = payments.completeDemoPayment(id, principal.getName(), outcome);
            redirect.addFlashAttribute("paymentMessage", message);
            return outcome == DemoPaymentOutcome.DECLINED
                    ? "redirect:/appointments/" + id + "/deposit/demo"
                    : "redirect:/appointments/mine";
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("paymentMessage", e.getMessage());
            return "redirect:/appointments/mine";
        }
    }
}