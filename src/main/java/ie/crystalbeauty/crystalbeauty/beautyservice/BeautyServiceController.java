package ie.crystalbeauty.crystalbeauty.beautyservice;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/services")
public class BeautyServiceController {

    private final BeautyServiceService beautyServiceService;

    public BeautyServiceController(
            BeautyServiceService beautyServiceService) {
        this.beautyServiceService = beautyServiceService;
    }

    @GetMapping
    public List<BeautyService> getServices() {
        return beautyServiceService.getServices();
    }
}