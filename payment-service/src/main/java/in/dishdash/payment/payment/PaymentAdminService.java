package in.dishdash.payment.payment;

import in.dishdash.common.paging.Page;
import in.dishdash.payment.payment.PaymentDtos.AdminPayment;
import in.dishdash.payment.payment.PaymentDtos.AdminQuery;
import in.dishdash.payment.payment.PaymentDtos.Total;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only back-office view of payments. Nothing here can move money. */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PaymentAdminService {
    private final PaymentRepository payments;

    public Page<AdminPayment> list(AdminQuery q) {
        return Page.of(payments.findAll(
                        PaymentRepository.matching(q.status, q.q),
                        q.pageable(Sort.by(Sort.Direction.DESC, "createdAt", "id")))
                .map(AdminPayment::of));
    }

    public AdminPayment get(UUID id) {
        return payments.findById(id).map(AdminPayment::of).orElseThrow(PaymentService::notFound);
    }

    /** Every status is present (zeros included), so the dashboard never has to guess what is missing. */
    public List<Total> summary() {
        List<PaymentRepository.StatusTotal> found = payments.totals();
        return Arrays.stream(PaymentStatus.values())
                .map(s -> Total.of(found.stream()
                        .filter(t -> t.status() == s)
                        .findFirst()
                        .orElse(new PaymentRepository.StatusTotal(s, 0, BigDecimal.ZERO))))
                .toList();
    }
}
