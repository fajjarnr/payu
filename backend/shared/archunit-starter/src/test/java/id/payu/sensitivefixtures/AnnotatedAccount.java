package id.payu.sensitivefixtures;

import id.payu.security.annotation.Sensitive;

public class AnnotatedAccount {
    @Sensitive
    private String accountNumber;

    public String getAccountNumber() {
        return accountNumber;
    }
}
