package ie.crystalbeauty.crystalbeauty.appointment;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.ZoneId;

@Controller
public class StaffAppointmentController {
    private final StaffAppointmentService appointments;

    public StaffAppointmentController(StaffAppointmentService appointments) {
        this.appointments = appointments;
    }

    @GetMapping("/staff/appointments")
    public String list(@RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("appointments", appointments.list(page));
        model.addAttribute("displayZone", ZoneId.of("Europe/Dublin"));
        return "staff/appointments";
    }
}