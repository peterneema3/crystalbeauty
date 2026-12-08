package ie.crystalbeauty.crystalbeauty.payment;

import ie.crystalbeauty.crystalbeauty.account.CustomerAccount;
import ie.crystalbeauty.crystalbeauty.appointment.AppointmentRepository;
import ie.crystalbeauty.crystalbeauty.appointment.AppointmentStatus;
import ie.crystalbeauty.crystalbeauty.beautyservice.BeautyService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

@Service
public class AppointmentPricing {

    private final AppointmentRepository appointments;

    public AppointmentPricing(
            AppointmentRepository appointments) {

        this.appointments = appointments;
    }

    public BigDecimal priceFor(
            BeautyService service,
            CustomerAccount account,
            Instant now) {

        BigDecimal price = service.getPrice();

        if ("Botox".equalsIgnoreCase(
                service.getName().trim())
                && service.getReturningCustomerPrice() != null
                && appointments.hasCompletedBotox(
                account.getId(),
                AppointmentStatus.COMPLETED,
                now)) {

            price = service.getReturningCustomerPrice();
        }

        if (price == null || price.signum() <= 0) {
            throw new IllegalArgumentException(
                    "This service has no valid price. "
                            + "Please contact reception.");
        }

        return price.setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal depositFor(BigDecimal price) {

        BigDecimal deposit = price
                .multiply(new BigDecimal("0.25"))
                .setScale(2, RoundingMode.HALF_UP);

        if (deposit.compareTo(
                new BigDecimal("0.50")) < 0) {

            throw new IllegalArgumentException(
                    "This deposit is too small for online "
                            + "payment. Please contact reception.");
        }

        return deposit;
    }
}