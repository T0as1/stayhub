package stayhub.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** A charge or a refund. */
public class Payment {
    private long id;
    private final long reservationId;
    private final BigDecimal amount;
    private final String method;
    private final PaymentType type;
    private PaymentStatus status;
    private LocalDateTime paidAt;
    private String gatewayRef;
    public Payment(long id, long reservationId, BigDecimal amount, String method, PaymentType type, PaymentStatus status, LocalDateTime paidAt, String gatewayRef) {
        this.id = id;
        this.reservationId = reservationId;
        this.amount = amount;
        this.method = method;
        this.type = type;
        this.status = status;
        this.paidAt = paidAt;
        this.gatewayRef = gatewayRef;
    }

    public long getId() { return id; }
    public long getReservationId() { return reservationId; }
    public BigDecimal getAmount() { return amount; }
    public String getMethod() { return method; }
    public PaymentType getType() { return type; }
    public PaymentStatus getStatus() { return status; }
    public LocalDateTime getPaidAt() { return paidAt; }
    public String getGatewayRef() { return gatewayRef; }
    public void setId(long id) { this.id = id; }
    public void setPaidAt(LocalDateTime paidAt) { this.paidAt = paidAt; }
    public void setGatewayRef(String gatewayRef) { this.gatewayRef = gatewayRef; }

    public void markApproved(String ref) { this.status = PaymentStatus.APPROVED; this.gatewayRef = ref; }
    public void markDeclined() { this.status = PaymentStatus.DECLINED; }

}
