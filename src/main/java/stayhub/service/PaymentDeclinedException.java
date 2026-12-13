package stayhub.service;

/** Thrown when the payment gateway declines a payment. */
public class PaymentDeclinedException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    public PaymentDeclinedException(String message) { super(message); }
}
