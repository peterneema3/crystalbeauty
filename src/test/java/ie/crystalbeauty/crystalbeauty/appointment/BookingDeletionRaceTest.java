package ie.crystalbeauty.crystalbeauty.appointment;

import ie.crystalbeauty.crystalbeauty.account.*;
import ie.crystalbeauty.crystalbeauty.beautyservice.*;
import ie.crystalbeauty.crystalbeauty.payment.AppointmentPricing;
import ie.crystalbeauty.crystalbeauty.professional.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BookingDeletionRaceTest {
    @Test void treatmentDeletedWhileBookingWaitsForProfessionalIsRejectedBeforeInsert() {
        AppointmentRepository appointments = mock(AppointmentRepository.class);
        BeautyServiceRepository treatments = mock(BeautyServiceRepository.class);
        ProfessionalRepository professionals = mock(ProfessionalRepository.class);
        CustomerAccountRepository accounts = mock(CustomerAccountRepository.class);
        Professional professional = new Professional("Professional");
        ReflectionTestUtils.setField(professional, "id", 2L);
        BeautyService service = new BeautyService(); service.setProfessional(professional);
        when(accounts.findByEmail("customer@example.test")).thenReturn(Optional.of(new CustomerAccount("Customer", "customer@example.test", "unused")));
        when(treatments.findById(1L)).thenReturn(Optional.of(service));
        when(professionals.findForBooking(2L)).thenReturn(Optional.of(professional));
        when(treatments.existsById(1L)).thenReturn(false);
        AppointmentService booking = new AppointmentService(appointments, treatments, professionals, accounts, mock(AppointmentPricing.class));
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> booking.reserve(1L, new AppointmentForm(), "customer@example.test"));
        assertTrue(error.getMessage().contains("no longer available"));
        verify(appointments, never()).save(any());
    }
}