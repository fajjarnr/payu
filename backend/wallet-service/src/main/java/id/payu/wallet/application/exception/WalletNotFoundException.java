package id.payu.wallet.application.exception;

import id.payu.api.common.exception.ResourceNotFoundException;

/**
 * Exception thrown when a wallet is not found.
 */
public class WalletNotFoundException extends ResourceNotFoundException {

    public WalletNotFoundException(String identifier) {
        super("Wallet", identifier);
    }

    // RNFE-CODE-MSG-BINDING-001 fixed: the unused (code, message) ctor was
    // deleted — it mis-bound to ResourceNotFoundException(resourceType,
    // resourceId), mangling message and downgrading the code. All prod
    // callers use the 1-arg ctor above (correctly bound).
}
