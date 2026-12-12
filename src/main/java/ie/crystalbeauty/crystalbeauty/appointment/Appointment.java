package ie.crystalbeauty.crystalbeauty.appointment;

import ie.crystalbeauty.crystalbeauty.account.CustomerAccount;
import ie.crystalbeauty.crystalbeauty.beautyservice.BeautyService;
import ie.crystalbeauty.crystalbeauty.payment.DepositStatus;
import ie.crystalbeauty.crystalbeauty.payment.ReceptionPaymentMethod;
import ie.crystalbeauty.crystalbeauty.professional.Professional;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "appointment")
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String customerName;

    @Column(nullable = false, length = 254)
    private String email;

    @ManyToOne(optional = false)
    @JoinColumn(name = "beauty_service_id", nullable = false)
    private BeautyService beautyService;

    @ManyToOne(optional = false)
    @JoinColumn(name = "professional_id", nullable = false)
    private Professional professional;

    @ManyToOne
    @JoinColumn(name = "customer_account_id")
    private CustomerAccount customerAccount;

    @Column(nullable = false)
    private Instant startTime;

    @Column(nullable = false)
    private Instant endTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AppointmentStatus status;

    private Instant holdExpiresAt;

    // Nullable for appointments created before deposit checkout.
    @Column(precision = 10, scale = 2)
    private BigDecimal bookedPrice;

    @Column(precision = 10, scale = 2)
    private BigDecimal depositAmount;

    @Enumerated(EnumType.STRING)
    private DepositStatus depositStatus;

    @Column(unique = true)
    private String checkoutSessionId;

    @Column(length = 4096)
    private String checkoutUrl;

    @Column(unique = true)
    private String paymentIntentId;

    private Instant depositPaidAt;

    private String refundId;

    private Instant cancelledAt;

    @Column(precision = 10, scale = 2)
    private BigDecimal refundAmount;

    @Column(precision = 10, scale = 2)
    private BigDecimal receptionAmount;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ReceptionPaymentMethod receptionPaymentMethod;

    @Column(unique = true)
    private String receptionPaymentReference;

    private Instant receptionPaidAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reception_paid_by_id")
    private CustomerAccount receptionPaidBy;

    private Instant completedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "completed_by_id")
    private CustomerAccount completedBy;

    public Appointment() {
    }

    public Long getId() {
        return id;
    }

    public String getCustomerName() {
        return customerName;
    }

    public void setCustomerName(String customerName) {
        this.customerName = customerName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public BeautyService getBeautyService() {
        return beautyService;
    }

    public void setBeautyService(BeautyService beautyService) {
        this.beautyService = beautyService;
    }

    public Professional getProfessional() {
        return professional;
    }

    public void setProfessional(Professional professional) {
        this.professional = professional;
    }

    public CustomerAccount getCustomerAccount() {
        return customerAccount;
    }

    public void setCustomerAccount(CustomerAccount customerAccount) {
        this.customerAccount = customerAccount;
    }

    public Instant getStartTime() {
        return startTime;
    }

    public void setStartTime(Instant startTime) {
        this.startTime = startTime;
    }

    public Instant getEndTime() {
        return endTime;
    }

    public void setEndTime(Instant endTime) {
        this.endTime = endTime;
    }

    public AppointmentStatus getStatus() {
        return status;
    }

    public void setStatus(AppointmentStatus status) {
        this.status = status;
    }

    public Instant getHoldExpiresAt() {
        return holdExpiresAt;
    }

    public void setHoldExpiresAt(Instant holdExpiresAt) {
        this.holdExpiresAt = holdExpiresAt;
    }

    public BigDecimal getBookedPrice() {
        return bookedPrice;
    }

    public void setBookedPrice(BigDecimal bookedPrice) {
        this.bookedPrice = bookedPrice;
    }

    public BigDecimal getDepositAmount() {
        return depositAmount;
    }

    public void setDepositAmount(BigDecimal depositAmount) {
        this.depositAmount = depositAmount;
    }

    public DepositStatus getDepositStatus() {
        return depositStatus;
    }

    public void setDepositStatus(DepositStatus depositStatus) {
        this.depositStatus = depositStatus;
    }

    public String getCheckoutSessionId() {
        return checkoutSessionId;
    }

    public void setCheckoutSessionId(String checkoutSessionId) {
        this.checkoutSessionId = checkoutSessionId;
    }

    public String getCheckoutUrl() {
        return checkoutUrl;
    }

    public void setCheckoutUrl(String checkoutUrl) {
        this.checkoutUrl = checkoutUrl;
    }

    public String getPaymentIntentId() {
        return paymentIntentId;
    }

    public void setPaymentIntentId(String paymentIntentId) {
        this.paymentIntentId = paymentIntentId;
    }

    public Instant getDepositPaidAt() {
        return depositPaidAt;
    }

    public void setDepositPaidAt(Instant depositPaidAt) {
        this.depositPaidAt = depositPaidAt;
    }

    public String getRefundId() {
        return refundId;
    }

    public void setRefundId(String refundId) {
        this.refundId = refundId;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public void setCancelledAt(Instant cancelledAt) {
        this.cancelledAt = cancelledAt;
    }

    public BigDecimal getRefundAmount() {
        return refundAmount;
    }

    public void setRefundAmount(BigDecimal refundAmount) {
        this.refundAmount = refundAmount;
    }

    public BigDecimal getRemainingBalance() {
        if (status == AppointmentStatus.CANCELLED) {
            return new BigDecimal("0.00");
        }

        if (bookedPrice == null) {
            return null;
        }

        BigDecimal balance = bookedPrice;
        if (depositStatus == DepositStatus.PAID) {
            if (depositAmount == null) return null;
            balance = balance.subtract(depositAmount);
        }
        return receptionAmount == null ? balance : balance.subtract(receptionAmount);
    }

    public BigDecimal getReceptionAmount() { return receptionAmount; }
    public void setReceptionAmount(BigDecimal amount) { this.receptionAmount = amount; }
    public ReceptionPaymentMethod getReceptionPaymentMethod() { return receptionPaymentMethod; }
    public void setReceptionPaymentMethod(ReceptionPaymentMethod method) { this.receptionPaymentMethod = method; }
    public String getReceptionPaymentReference() { return receptionPaymentReference; }
    public void setReceptionPaymentReference(String reference) { this.receptionPaymentReference = reference; }
    public Instant getReceptionPaidAt() { return receptionPaidAt; }
    public void setReceptionPaidAt(Instant paidAt) { this.receptionPaidAt = paidAt; }
    public CustomerAccount getReceptionPaidBy() { return receptionPaidBy; }
    public void setReceptionPaidBy(CustomerAccount account) { this.receptionPaidBy = account; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
    public CustomerAccount getCompletedBy() { return completedBy; }
    public void setCompletedBy(CustomerAccount account) { this.completedBy = account; }

    public boolean hasReceptionPaymentData() {
        return receptionAmount != null || receptionPaymentMethod != null
                || receptionPaymentReference != null || receptionPaidAt != null || receptionPaidBy != null;
    }
}