package stayhub.model;

/** Payment input. A full card number is never kept (CON-4). */
public record PaymentDetails(String method, String cardLast4, String holderName) { }
