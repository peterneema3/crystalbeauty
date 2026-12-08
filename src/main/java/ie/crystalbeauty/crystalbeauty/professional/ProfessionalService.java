package ie.crystalbeauty.crystalbeauty.professional;

import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ProfessionalService {

    private final ProfessionalRepository professionalRepository;

    public ProfessionalService(
            ProfessionalRepository professionalRepository) {
        this.professionalRepository = professionalRepository;
    }

    public List<Professional> getProfessionals() {
        return professionalRepository.findAll();
    }
}