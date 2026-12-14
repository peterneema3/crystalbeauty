package ie.crystalbeauty.crystalbeauty.beautyservice;

import ie.crystalbeauty.crystalbeauty.account.*;
import ie.crystalbeauty.crystalbeauty.appointment.AppointmentRepository;
import ie.crystalbeauty.crystalbeauty.professional.ProfessionalRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Locale;

@Service
public class AdminTreatmentService {
    private static final Logger log = LoggerFactory.getLogger(AdminTreatmentService.class);
    private final BeautyServiceRepository treatments;
    private final AppointmentRepository appointments;
    private final ProfessionalRepository professionals;
    private final CustomerAccountRepository accounts;

    public AdminTreatmentService(BeautyServiceRepository treatments, AppointmentRepository appointments,
                                 ProfessionalRepository professionals, CustomerAccountRepository accounts) {
        this.treatments = treatments;
        this.appointments = appointments;
        this.professionals = professionals;
        this.accounts = accounts;
    }

    @Transactional(readOnly = true)
    public Page<TreatmentView> list(int page) {
        return treatments.findAll(PageRequest.of(Math.max(0, page), 20, Sort.by("name", "id")))
                .map(this::view);
    }

    @Transactional(readOnly = true)
    public TreatmentView preview(Long id) {
        return view(treatments.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Treatment not found")));
    }

    @Transactional
    public boolean deleteUnused(Long id, String administratorEmail, boolean confirmed) {
        CustomerAccount administrator = requireAdministrator(administratorEmail);
        if (!confirmed) throw new IllegalArgumentException("Confirm the checkbox before deleting this treatment.");

        Long professionalId = treatments.findProfessionalIdForService(id).orElse(null);
        if (professionalId == null) return false;
        // Booking and deletion take this lock in the same order.
        professionals.findForBooking(professionalId).orElseThrow(() ->
                new IllegalArgumentException("The professional record changed. Refresh the treatment list."));
        BeautyService treatment = treatments.findForDeletion(id).orElse(null);
        if (treatment == null) return false;
        if (!treatment.getProfessional().getId().equals(professionalId)) {
            throw new IllegalArgumentException("The treatment changed. Review it again before deleting.");
        }
        // All statuses count: old, cancelled and completed bookings must keep their treatment.
        if (appointments.countByBeautyService_Id(id) > 0) {
            throw new IllegalArgumentException("This treatment has appointment history and cannot be deleted.");
        }
        treatments.delete(treatment);
        treatments.flush();
        log.info("Unused treatment {} deleted by administrator account {}", id, administrator.getId());
        return true;
    }

    private TreatmentView view(BeautyService treatment) {
        return new TreatmentView(treatment.getId(), treatment.getName(), treatment.getProfessional().getName(),
                treatment.getDurationMinutes(), treatment.getPrice(), appointments.countByBeautyService_Id(treatment.getId()));
    }

    private CustomerAccount requireAdministrator(String email) {
        if (email == null) throw forbidden();
        CustomerAccount account = accounts.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(this::forbidden);
        if (!account.isEnabled() || account.getRole() != AccountRole.ADMIN) throw forbidden();
        return account;
    }

    private ResponseStatusException forbidden() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "An enabled administrator account is required");
    }

    public record TreatmentView(Long id, String name, String professionalName,
                                int durationMinutes, BigDecimal price, long appointmentCount) { }
}