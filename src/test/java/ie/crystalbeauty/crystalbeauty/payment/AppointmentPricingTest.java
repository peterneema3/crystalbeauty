package ie.crystalbeauty.crystalbeauty.payment;

import ie.crystalbeauty.crystalbeauty.account.CustomerAccount;
import ie.crystalbeauty.crystalbeauty.appointment.AppointmentRepository;
import ie.crystalbeauty.crystalbeauty.appointment.AppointmentStatus;
import ie.crystalbeauty.crystalbeauty.beautyservice.BeautyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AppointmentPricingTest {

    private final AppointmentRepository appointments =
            mock(AppointmentRepository.class);

    private final AppointmentPricing pricing =
            new AppointmentPricing(appointments);

    private final CustomerAccount account =
            new CustomerAccount(
                    "Test Customer",
                    "customer@example.test",
                    "unused");

    private final BeautyService service =
            new BeautyService();

    private final Instant now =
            Instant.parse("2026-12-03T10:00:00Z");

    @BeforeEach
    void setUp() {

        ReflectionTestUtils.setField(
                account,
                "id",
                7L);

        service.setName("Botox");

        service.setPrice(
                new BigDecimal("250.00"));

        service.setReturningCustomerPrice(
                new BigDecimal("200.00"));
    }

    @Test
    void firstBotoxUsesStandardPrice() {

        BigDecimal actualPrice =
                pricing.priceFor(
                        service,
                        account,
                        now);

        assertEquals(
                new BigDecimal("250.00"),
                actualPrice);
    }

    @Test
    void previousCompletedBotoxUsesReturningPrice() {

        when(appointments.hasCompletedBotox(
                7L,
                AppointmentStatus.COMPLETED,
                now))
                .thenReturn(true);

        BigDecimal actualPrice =
                pricing.priceFor(
                        service,
                        account,
                        now);

        assertEquals(
                new BigDecimal("200.00"),
                actualPrice);

        verify(appointments).hasCompletedBotox(
                7L,
                AppointmentStatus.COMPLETED,
                now);
    }

    @Test
    void otherServicesDoNotUseBotoxDiscount() {

        service.setName("Facial");

        BigDecimal actualPrice =
                pricing.priceFor(
                        service,
                        account,
                        now);

        assertEquals(
                new BigDecimal("250.00"),
                actualPrice);

        verifyNoInteractions(appointments);
    }

    @Test
    void depositIsTwentyFivePercentAndRoundsHalfUp() {

        assertEquals(
                new BigDecimal("62.50"),
                pricing.depositFor(
                        new BigDecimal("250.00")));

        assertEquals(
                new BigDecimal("8.34"),
                pricing.depositFor(
                        new BigDecimal("33.34")));
    }

    @Test
    void invalidPricesAndTooSmallDepositsAreRejected() {

        service.setPrice(BigDecimal.ZERO);

        assertThrows(
                IllegalArgumentException.class,
                () -> pricing.priceFor(
                        service,
                        account,
                        now));

        assertThrows(
                IllegalArgumentException.class,
                () -> pricing.depositFor(
                        new BigDecimal("1.00")));
    }
}