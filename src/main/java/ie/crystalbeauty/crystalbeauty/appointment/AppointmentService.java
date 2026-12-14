package ie.crystalbeauty.crystalbeauty.appointment;

import ie.crystalbeauty.crystalbeauty.account.CustomerAccount;
import ie.crystalbeauty.crystalbeauty.account.CustomerAccountRepository;
import ie.crystalbeauty.crystalbeauty.beautyservice.BeautyService;
import ie.crystalbeauty.crystalbeauty.beautyservice.BeautyServiceRepository;
import ie.crystalbeauty.crystalbeauty.payment.AppointmentPricing;
import ie.crystalbeauty.crystalbeauty.payment.DepositStatus;
import ie.crystalbeauty.crystalbeauty.professional.Professional;
import ie.crystalbeauty.crystalbeauty.professional.ProfessionalRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class AppointmentService {

    private static final ZoneId DUBLIN =
            ZoneId.of("Europe/Dublin");

    private final AppointmentRepository appointmentRepository;
    private final BeautyServiceRepository beautyServiceRepository;
    private final ProfessionalRepository professionalRepository;
    private final CustomerAccountRepository accountRepository;
    private final AppointmentPricing pricing;

    public AppointmentService(
            AppointmentRepository appointmentRepository,
            BeautyServiceRepository beautyServiceRepository,
            ProfessionalRepository professionalRepository,
            CustomerAccountRepository accountRepository,
            AppointmentPricing pricing) {

        this.appointmentRepository = appointmentRepository;
        this.beautyServiceRepository = beautyServiceRepository;
        this.professionalRepository = professionalRepository;
        this.accountRepository = accountRepository;
        this.pricing = pricing;
    }

    @Transactional
    public Appointment reserve(
            Long serviceId,
            AppointmentForm form,
            String accountEmail) {

        CustomerAccount account = accountRepository
                .findByEmail(
                        accountEmail.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Your account could not be found. "
                                        + "Please sign in again."));

        BeautyService service = beautyServiceRepository
                .findById(serviceId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "This service is unavailable."));

        Professional professional = professionalRepository
                .findForBooking(service.getProfessional().getId())
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "This professional is unavailable."));

        // Deletion uses the same professional lock. Recheck after waiting for it.
        if (!beautyServiceRepository.existsById(serviceId)) {
            throw new IllegalArgumentException(
                    "This treatment is no longer available. Please choose another.");
        }

        Instant now = Instant.now();

        LocalDateTime requestedTime = LocalDateTime.of(
                form.getDate(),
                form.getTime());

        if (DUBLIN.getRules()
                .getValidOffsets(requestedTime)
                .size() != 1) {

            throw new IllegalArgumentException(
                    "This time is affected by the clock change. "
                            + "Please choose another time.");
        }

        ZonedDateTime start = requestedTime.atZone(DUBLIN);
        ZonedDateTime end = start.plusMinutes(
                service.getDurationMinutes());

        if (!start.toInstant().isAfter(now)) {
            throw new IllegalArgumentException(
                    "Please choose a future date and time.");
        }

        if (!isWithinWorkingHours(start, end)) {
            checkNeemaException(service, start, now);
        }

        long overlaps = appointmentRepository.countOverlapping(
                professional.getId(),
                start.toInstant(),
                end.toInstant(),
                now,
                AppointmentStatus.CONFIRMED,
                AppointmentStatus.COMPLETED,
                AppointmentStatus.PENDING_PAYMENT);

        if (overlaps > 0) {
            throw new IllegalArgumentException(
                    "This time is unavailable. "
                            + "Please choose another time.");
        }

        Appointment appointment = new Appointment();

        appointment.setCustomerAccount(account);
        appointment.setCustomerName(
                form.getCustomerName().trim());
        appointment.setEmail(form.getEmail().trim());
        appointment.setBeautyService(service);
        appointment.setProfessional(professional);
        appointment.setStartTime(start.toInstant());
        appointment.setEndTime(end.toInstant());

        appointment.setBookedPrice(
                pricing.priceFor(service, account, now));

        appointment.setDepositAmount(
                pricing.depositFor(
                        appointment.getBookedPrice()));

        appointment.setDepositStatus(DepositStatus.UNPAID);
        appointment.setStatus(
                AppointmentStatus.PENDING_PAYMENT);

        appointment.setHoldExpiresAt(
                now.plus(Duration.ofMinutes(15)));

        return appointmentRepository.save(appointment);
    }

    @Transactional(readOnly = true)
    public List<LocalTime> getAvailableTimes(
            Long serviceId,
            LocalDate date) {

        BeautyService service = beautyServiceRepository
                .findById(serviceId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "This service is unavailable."));

        List<LocalTime> availableTimes = new ArrayList<>();
        Instant now = Instant.now();

        for (int minute = 0; minute < 24 * 60; minute += 30) {

            LocalTime time = LocalTime.of(
                    minute / 60,
                    minute % 60);

            LocalDateTime requestedTime =
                    LocalDateTime.of(date, time);

            if (DUBLIN.getRules()
                    .getValidOffsets(requestedTime)
                    .size() != 1) {
                continue;
            }

            ZonedDateTime start =
                    requestedTime.atZone(DUBLIN);

            ZonedDateTime end = start.plusMinutes(
                    service.getDurationMinutes());

            if (!start.toInstant().isAfter(now)) {
                continue;
            }

            if (!isWithinWorkingHours(start, end)) {
                try {
                    checkNeemaException(service, start, now);
                } catch (IllegalArgumentException exception) {
                    continue;
                }
            }

            long overlaps =
                    appointmentRepository.countOverlapping(
                            service.getProfessional().getId(),
                            start.toInstant(),
                            end.toInstant(),
                            now,
                            AppointmentStatus.CONFIRMED,
                            AppointmentStatus.COMPLETED,
                            AppointmentStatus.PENDING_PAYMENT);

            if (overlaps == 0) {
                availableTimes.add(time);
            }
        }

        return availableTimes;
    }

    private boolean isWithinWorkingHours(
            ZonedDateTime start,
            ZonedDateTime end) {

        boolean workingDay =
                start.getDayOfWeek() != DayOfWeek.MONDAY
                        && start.getDayOfWeek()
                        != DayOfWeek.TUESDAY;

        return workingDay
                && start.toLocalDate()
                .equals(end.toLocalDate())
                && !start.toLocalTime()
                .isBefore(LocalTime.of(8, 0))
                && !end.toLocalTime()
                .isAfter(LocalTime.of(19, 0));
    }

    private void checkNeemaException(
            BeautyService service,
            ZonedDateTime start,
            Instant now) {

        boolean eligibleService =
                service.getName().equals("Bridal makeup")
                        || service.getName().equals(
                        "Editorial and photoshoot makeup");

        boolean neema = service.getProfessional()
                .getName()
                .equals("Neema Peter");

        if (!neema || !eligibleService) {
            throw new IllegalArgumentException(
                    "Appointments must fit within "
                            + "Wednesday to Sunday, 08:00–19:00.");
        }

        ZonedDateTime earliest =
                now.atZone(DUBLIN).plusDays(21);

        if (start.isBefore(earliest)) {
            throw new IllegalArgumentException(
                    "Neema's out-of-hours bridal and "
                            + "photoshoot appointments require "
                            + "at least 21 days' notice.");
        }
    }

    @Transactional(readOnly = true)
    public List<Appointment> getCustomerAppointments(
            String accountEmail) {

        return appointmentRepository
                .findByCustomerAccount_EmailOrderByStartTimeDesc(
                        accountEmail.trim()
                                .toLowerCase(Locale.ROOT));
    }
}