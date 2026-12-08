package ie.crystalbeauty.crystalbeauty.beautyservice;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class ServicePageController {

    private final BeautyServiceService beautyServiceService;

    public ServicePageController(
            BeautyServiceService beautyServiceService) {
        this.beautyServiceService = beautyServiceService;
    }

    @GetMapping({"/", "/services"})
    public String showServices(Model model) {
        model.addAttribute("services", beautyServiceService.getServices());
        return "services/list";
    }
}