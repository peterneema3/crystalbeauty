package ie.crystalbeauty.crystalbeauty.payment;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.security.Principal;

@Controller
@RequestMapping("/appointments/{id}/deposit")
public class DepositController {
    private final AppointmentPaymentService payments;

    public DepositController(AppointmentPaymentService payments) {
        this.payments = payments;
    }

    @PostMapping
    public String pay(@PathVariable Long id, Principal principal, RedirectAttributes redirect) {
        try {
            return "redirect:" + payments.startCheckout(id, principal.getName());
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("paymentMessage", e.getMessage());
            return "redirect:/appointments/mine";
        }
    }

    @PostMapping("/check")
    public String check(@PathVariable Long id, Principal principal, RedirectAttributes redirect) {
        payments.checkCustomerPayment(id, principal.getName());
        redirect.addFlashAttribute("paymentMessage", "Reservation status checked. All payments in this version are simulated.");
        return "redirect:/appointments/mine";
    }
}