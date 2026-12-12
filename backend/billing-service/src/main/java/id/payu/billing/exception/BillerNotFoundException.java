package id.payu.billing.exception;

import id.payu.api.common.exception.ResourceNotFoundException;

public class BillerNotFoundException extends ResourceNotFoundException {

    // BILLER-NOTFOUND-MSG-001 fixed: bind via the protected verbatim
    // (code, message, resourceType, resourceId) constructor — the previous
    // super("BILLER_NOT_FOUND", message) hit the public (resourceType,
    // resourceId) ctor, mangling the message and downgrading the code to
    // NOT_FOUND.
    public BillerNotFoundException(String message) {
        super("BILLER_NOT_FOUND", message, "Biller", null);
    }

    public BillerNotFoundException(String billerCode, String message) {
        super("BILLER_NOT_FOUND", message, "Biller", billerCode);
    }
}
