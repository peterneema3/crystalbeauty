package ie.crystalbeauty.crystalbeauty.appointment;

import ie.crystalbeauty.crystalbeauty.beautyservice.BeautyService;
import ie.crystalbeauty.crystalbeauty.beautyservice.BeautyServiceService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

@Controller
@RequestMapping("/appointments")
public class AppointmentController {

    private final BeautyServiceService beautyServiceService;
    private final AppointmentService appointmentService;

    public AppointmentController(
            BeautyServiceService beautyServiceService,
            AppointmentService appointmentService) {

        this.beautyServiceService = beautyServiceService;
        this.appointmentService = appointmentService;
    }

    @GetMapping("/mine")
    public String showMyAppointments(
            Principal principal,
            Model model) {

        model.addAttribute(
                "appointments",
                appointmentService.getCustomerAppointments(
                        principal.getName()));

        model.addAttribute(
                "displayZone",
                ZoneId.of("Europe/Dublin"));

        model.addAttribute("currentTime", Instant.now());

        return "appointments/mine";
    }

    @GetMapping("/new")
    public String showForm(
            @RequestParam Long serviceId,
            @RequestParam(required = false)
            @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE)
            LocalDate date,
            Model model) {

        BeautyService service =
                beautyServiceService.getServiceById(serviceId);

        if (service == null) {
            return "redirect:/services";
        }

        LocalDate selectedDate = date;

        if (selectedDate == null) {
            selectedDate = LocalDate.now(
                    ZoneId.of("Europe/Dublin"));
        }

        AppointmentForm form = new AppointmentForm();
        form.setDate(selectedDate);

        model.addAttribute("service", service);
        model.addAttribute("appointmentForm", form);
        model.addAttribute("selectedDate", selectedDate);

        model.addAttribute(
                "availableTimes",
                appointmentService.getAvailableTimes(
                        serviceId,
                        selectedDate));

        return "appointments/form";
    }

    @PostMapping("/reserve")
    public String reserve(
            @RequestParam Long serviceId,
            @Valid
            @ModelAttribute("appointmentForm")
            AppointmentForm form,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes,
            Principal principal) {

        BeautyService service =
                beautyServiceService.getServiceById(serviceId);

        if (service == null) {
            return "redirect:/services";
        }

        LocalDate selectedDate = form.getDate();

        if (selectedDate == null) {
            selectedDate = LocalDate.now(
                    ZoneId.of("Europe/Dublin"));
        }

        model.addAttribute("service", service);
        model.addAttribute("selectedDate", selectedDate);

        model.addAttribute(
                "availableTimes",
                appointmentService.getAvailableTimes(
                        serviceId,
                        selectedDate));

        if (bindingResult.hasErrors()) {
            return "appointments/form";
        }

        try {
            Appointment appointment =
                    appointmentService.reserve(
                            serviceId,
                            form,
                            principal.getName());

            redirectAttributes.addFlashAttribute(
                    "bookingMessage",
                    "Reservation " + appointment.getId()
                            + " is awaiting its deposit. "
                            + "The time is held for 15 minutes. "
                            + "Pay the deposit below to confirm "
                            + "your booking.");

            return "redirect:/appointments/mine";

        } catch (IllegalArgumentException exception) {

            bindingResult.reject(
                    "booking.invalid",
                    exception.getMessage());

            model.addAttribute(
                    "availableTimes",
                    appointmentService.getAvailableTimes(
                            serviceId,
                            selectedDate));

            return "appointments/form";
        }
    }
}