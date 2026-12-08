package ie.crystalbeauty.crystalbeauty.beautyservice;

import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class BeautyServiceService {

    private final BeautyServiceRepository beautyServiceRepository;

    public BeautyServiceService(
            BeautyServiceRepository beautyServiceRepository) {
        this.beautyServiceRepository = beautyServiceRepository;
    }

    public List<BeautyService> getServices() {
        return beautyServiceRepository.findAll();
    }
    public BeautyService getServiceById(Long id) {
        return beautyServiceRepository.findById(id).orElse(null);
    }
}