package id.payu.lending.domain.port.out;

import java.math.BigDecimal;
import java.util.UUID;

public interface WalletPaymentPort {
    String collectRepayment(UUID loanId, UUID accountId, BigDecimal amount, String currency,
                            String referenceId, String description);

    /**
     * Credit a user's wallet — PayLater purchase disburses the loan amount
     * into the wallet. Idempotent by referenceId on the wallet side.
     */
    String creditAccount(String accountId, BigDecimal amount, String currency,
                         String referenceId, String description);
}
