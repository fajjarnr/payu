package id.payu.archunit.fixtures.tx;

import org.springframework.transaction.annotation.Transactional;

public class SpringTxFixtures {

    @Transactional
    public void write() {
    }

    @Transactional(readOnly = true)
    public void readOnly() {
    }

    public void notTransactional() {
    }
}
