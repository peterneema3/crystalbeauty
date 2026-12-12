package ie.crystalbeauty.crystalbeauty.payment;

public enum ReceptionPaymentMethod {
    CASH("Cash"),
    CARD("Card"),
    MOBILE("Mobile payment");

    private final String displayName;

    ReceptionPaymentMethod(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() { return displayName; }
}