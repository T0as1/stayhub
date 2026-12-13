package stayhub.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import stayhub.repository.ReservationRepository;
import stayhub.model.*;

/** Builds invoices from reservations and applies the tax rate of the platform settings. */
public class InvoiceService {
    private final PlatformSettings settings;
    private final ReservationRepository reservations;

    public InvoiceService(PlatformSettings settings, ReservationRepository reservations) { this.settings = settings; this.reservations = reservations; }

    /** Room lines, a discount line if a promotion was used, and tax. The reservation total is the price after discount. */
    public Invoice buildInvoice(Reservation reservation) {
        Invoice inv = new Invoice(0, reservation.getId(), new ArrayList<>(), BigDecimal.ZERO, BigDecimal.ZERO, false);
        BigDecimal gross = BigDecimal.ZERO;
        int number = 0, count = reservation.getRooms().size();               // the hotel may assign another room at check-in, so no room number is printed
        for (ReservationRoom rr : reservation.getRooms()) {
            BigDecimal amount = rr.subtotal(reservation.nights());
            inv.addLine("Room " + ++number + " of " + count + ": " + reservation.nights() + " night(s) at " + rr.getNightlyRate(), amount);
            gross = gross.add(amount);
        }
        BigDecimal discount = gross.subtract(reservation.getTotalPrice());
        if (discount.signum() > 0) inv.addLine("Promotion " + reservation.getPromoCode(), discount.negate());
        inv.computeTotal(settings);
        return inv;
    }

    /** UC-10: the invoice of a changed reservation. The refunds of the stored invoice stay on it. */
    Invoice rebuildInvoice(Reservation changed) {
        Invoice stored = find(changed.getId()), invoice = buildInvoice(changed);
        stored.getLines().stream().filter(InvoiceLine::isRefund).forEach(line -> invoice.addLine(line.getDescription(), line.getAmount()));
        invoice.computeTotal(settings);
        invoice.setId(stored.getId());
        return invoice;
    }

    /** UC-11 and UC-39: records an approved refund on the invoice, so that the guest does not owe the money again at check-out. */
    void recordRefund(long reservationId, String reason, BigDecimal amount) { reservations.addRefundLine(reservationId, "Refund " + reason, amount); }

    /**
     * UC-19: the stored invoice with the extra services, followed by the payments as negative lines. The total of the bill is the balance
     * that is still due. The bill is only shown, it is never stored.
     */
    public Invoice buildFinalBill(long reservationId) {
        Invoice stored = find(reservationId);
        Invoice bill = new Invoice(stored.getId(), reservationId, new ArrayList<>(stored.getLines()), stored.getTaxAmount(), stored.getTotal(), false);
        for (Payment payment : reservations.findPayments(reservationId)) {
            if (payment.getStatus() != PaymentStatus.APPROVED) continue;
            boolean charge = payment.getType() == PaymentType.CHARGE;
            bill.addLine((charge ? "Paid on " : "Refunded on ") + payment.getPaidAt().toLocalDate() + " (" + payment.getMethod() + ")", charge ? payment.getAmount().negate() : payment.getAmount());
        }
        bill.setTotal(stored.getTotal().subtract(amountPaid(reservationId)));
        return bill;
    }

    /** The approved charges minus the approved refunds of a reservation. */
    BigDecimal amountPaid(long reservationId) {
        BigDecimal paid = BigDecimal.ZERO.setScale(2);
        for (Payment payment : reservations.findPayments(reservationId)) {
            if (payment.getStatus() == PaymentStatus.APPROVED) paid = payment.getType() == PaymentType.CHARGE ? paid.add(payment.getAmount()) : paid.subtract(payment.getAmount());
        }
        return paid;
    }

    private Invoice find(long reservationId) {
        Invoice invoice = reservations.findInvoice(reservationId);
        if (invoice == null) throw new IllegalStateException("Reservation " + reservationId + " has no invoice");
        return invoice;
    }

    /** UC-19: closes the invoice at check-out; a finalized invoice keeps its tax rate. */
    public Invoice finalizeInvoice(long reservationId) {
        Invoice invoice = find(reservationId);
        invoice.finalizeInvoice();
        return reservations.saveInvoice(invoice);
    }

    /** UC-20: adds a line for an extra service and recomputes the total. */
    public void addServiceLine(long reservationId, ExtraService service, int quantity) {
        if (quantity < 1) throw new IllegalArgumentException("Quantity must be at least 1");
        Invoice invoice = find(reservationId);
        invoice.addLine(service.getName() + ": " + quantity + " at " + service.getPrice(), service.priceFor(quantity));
        invoice.computeTotal(settings);
        reservations.saveInvoice(invoice);
    }
}
