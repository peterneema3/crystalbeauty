package ie.crystalbeauty.crystalbeauty.appointment;

import ie.crystalbeauty.crystalbeauty.payment.DepositStatus;
import ie.crystalbeauty.crystalbeauty.payment.ReceptionPaymentMethod;
import ie.crystalbeauty.crystalbeauty.payment.ReceptionPaymentService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;

@Service
public class StaffAppointmentService {
    private final AppointmentRepository appointments;
    private final ReceptionPaymentService reception;

    public StaffAppointmentService(AppointmentRepository appointments, ReceptionPaymentService reception) {
        this.appointments = appointments;
        this.reception = reception;
    }

    @Transactional(readOnly = true)
    public Page<AppointmentView> list(int page) {
        return appointments.findAll(PageRequest.of(Math.max(0, page), 20,
                        Sort.by(Sort.Direction.DESC, "startTime", "id")))
                .map(this::view);
    }

    @Transactional(readOnly = true)
    public AppointmentView get(Long id) {
        return view(appointments.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Appointment not found")));
    }

    private AppointmentView view(Appointment a) {
        var state = reception.assess(a);
        return new AppointmentView(a.getId(), a.getCustomerName(), a.getEmail(),
                a.getBeautyService().getName(), a.getProfessional().getName(),
                a.getStartTime(), a.getEndTime(), a.getStatus(), a.getDepositStatus(),
                a.getBookedPrice(), a.getDepositAmount(), a.getRefundAmount(), a.getRemainingBalance(),
                a.getReceptionAmount(), a.getReceptionPaymentMethod(), a.getReceptionPaymentReference(),
                a.getReceptionPaidAt(), a.getReceptionPaidBy() == null ? null : a.getReceptionPaidBy().getName(),
                a.getCompletedAt(), a.getCompletedBy() == null ? null : a.getCompletedBy().getName(),
                state.canRecord(), state.canComplete(), state.explanation());
    }

    public record AppointmentView(Long id, String customerName, String email,
                                  String serviceName, String professionalName,
                                  Instant startTime, Instant endTime, AppointmentStatus status,
                                  DepositStatus depositStatus, BigDecimal bookedPrice,
                                  BigDecimal depositAmount, BigDecimal refundAmount,
                                  BigDecimal remainingBalance, BigDecimal receptionAmount,
                                  ReceptionPaymentMethod receptionPaymentMethod, String receptionPaymentReference,
                                  Instant receptionPaidAt, String receptionStaffName, Instant completedAt,
                                  String completedStaffName, boolean canRecordReceptionPayment,
                                  boolean canComplete, String receptionExplanation) { }
}