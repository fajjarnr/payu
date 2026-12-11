package id.payu.account.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import id.payu.account.domain.model.Account;
import id.payu.account.domain.model.User;
import id.payu.account.domain.port.out.AccountPersistencePort;
import id.payu.account.domain.port.out.UserPersistencePort;
import id.payu.account.interfaces.dto.PhoneLookupResponse;
import id.payu.api.common.response.ApiResponse;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Plain-instantiation characterization of AccountLookupController
 * (account-service) — DELTA ONLY.
 *
 * <p>AccountWebControllersTest (standalone MockMvc) already pins found with
 * 10-digit masking, user-absent not-found, and account-absent not-found via
 * jsonPath. This class adds what MockMvc cannot observe or did not assert:
 * full envelope (success/error/pagination/meta-prefix) + ALL data fields of
 * both factories, the user-absent short-circuit (account port never called),
 * explicit user-id eq verify, mask boundary cells, blank-phone passthrough, and
 * username-null handling. Existing standalone MockMvc setup also bypasses
 * @PreAuthorize (no security filter chain) — authorization is claimed by
 * neither suite. Null phone is excluded (required @RequestParam binding
 * rejects it before the controller); log-line masking is not asserted.
 */
class AccountLookupControllerTest {

    private AccountLookupController controller;
    private UserPersistencePort userPort;
    private AccountPersistencePort accountPort;

    private static final UUID USER_ID = UUID.fromString("3f8a2b6c-1234-4abc-9def-0123456789ab");

    @BeforeEach
    void setUp() {
        userPort = mock(UserPersistencePort.class);
        accountPort = mock(AccountPersistencePort.class);
        controller = new AccountLookupController(userPort, accountPort);
    }

    private User userFixture(String username) {
        User user = new User();
        user.setId(USER_ID);
        user.setUsername(username);
        return user;
    }

    private Account accountFixture(String accountNumber) {
        Account account = new Account();
        account.setAccountNumber(accountNumber);
        return account;
    }

    private void assertEnvelope(ResponseEntity<ApiResponse<PhoneLookupResponse>> r) {
        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertTrue(r.getBody().isSuccess());
        assertNull(r.getBody().getError());
        assertNull(r.getBody().getPagination());
        assertTrue(r.getBody().getMeta().getRequestId().startsWith("req-"));
    }

    private void assertNotFoundData(PhoneLookupResponse data) {
        assertEquals(false, data.isFound());
        assertNull(data.getAccountName());
        assertNull(data.getMaskedAccountNumber());
        assertEquals("AccountEntity not found for this phone number", data.getMessage());
    }

    @Test
    void foundFullEnvelopeAndDataFields() {
        when(userPort.findByPhoneNumber("08123456789")).thenReturn(Optional.of(userFixture("budi")));
        when(accountPort.findByUserIdAndAllowPhoneLookupTrue(USER_ID))
                .thenReturn(Optional.of(accountFixture("12345")));

        ResponseEntity<ApiResponse<PhoneLookupResponse>> r = controller.lookupByPhone("08123456789");

        assertEnvelope(r);
        PhoneLookupResponse data = r.getBody().getData();
        assertEquals(true, data.isFound());
        assertEquals("budi", data.getAccountName());
        assertEquals("*2345", data.getMaskedAccountNumber());
        assertEquals("AccountEntity found", data.getMessage());
        verify(accountPort).findByUserIdAndAllowPhoneLookupTrue(eq(USER_ID));
    }

    @Test
    void userAbsentNotFoundEnvelopeAndAccountPortNeverCalled() {
        when(userPort.findByPhoneNumber("08000000000")).thenReturn(Optional.empty());

        ResponseEntity<ApiResponse<PhoneLookupResponse>> r = controller.lookupByPhone("08000000000");

        assertEnvelope(r);
        assertNotFoundData(r.getBody().getData());
        verifyNoInteractions(accountPort);
    }

    @Test
    void accountAbsentNotFoundEnvelopeAndUserIdPin() {
        when(userPort.findByPhoneNumber("08123456789")).thenReturn(Optional.of(userFixture("budi")));
        when(accountPort.findByUserIdAndAllowPhoneLookupTrue(USER_ID)).thenReturn(Optional.empty());

        ResponseEntity<ApiResponse<PhoneLookupResponse>> r = controller.lookupByPhone("08123456789");

        assertEnvelope(r);
        assertNotFoundData(r.getBody().getData());
        verify(accountPort).findByUserIdAndAllowPhoneLookupTrue(eq(USER_ID));
        verify(userPort).findByPhoneNumber("08123456789");
        verify(accountPort, never()).findByUserIdAndAllowPhoneLookupTrue(null);
    }

    @Test
    void maskNullAccountNumberFourStarsFoundTrue() {
        when(userPort.findByPhoneNumber(any())).thenReturn(Optional.of(userFixture("budi")));
        when(accountPort.findByUserIdAndAllowPhoneLookupTrue(USER_ID))
                .thenReturn(Optional.of(accountFixture(null)));

        PhoneLookupResponse data = controller.lookupByPhone("0812").getBody().getData();

        assertEquals(true, data.isFound());
        assertEquals("****", data.getMaskedAccountNumber());
    }

    @Test
    void maskLen3FourStars() {
        when(userPort.findByPhoneNumber(any())).thenReturn(Optional.of(userFixture("budi")));
        when(accountPort.findByUserIdAndAllowPhoneLookupTrue(USER_ID))
                .thenReturn(Optional.of(accountFixture("123")));

        assertEquals("****", controller.lookupByPhone("0812").getBody().getData().getMaskedAccountNumber());
    }

    @Test
    void maskLen4VerbatimRepeatZero() {
        when(userPort.findByPhoneNumber(any())).thenReturn(Optional.of(userFixture("budi")));
        when(accountPort.findByUserIdAndAllowPhoneLookupTrue(USER_ID))
                .thenReturn(Optional.of(accountFixture("1234")));

        assertEquals("1234", controller.lookupByPhone("0812").getBody().getData().getMaskedAccountNumber());
    }

    @Test
    void maskLen5OneStar() {
        when(userPort.findByPhoneNumber(any())).thenReturn(Optional.of(userFixture("budi")));
        when(accountPort.findByUserIdAndAllowPhoneLookupTrue(USER_ID))
                .thenReturn(Optional.of(accountFixture("12345")));

        assertEquals("*2345", controller.lookupByPhone("0812").getBody().getData().getMaskedAccountNumber());
    }

    @Test
    void blankPhonePassthroughToPortNotFound200() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        when(userPort.findByPhoneNumber(captor.capture())).thenReturn(Optional.empty());

        ResponseEntity<ApiResponse<PhoneLookupResponse>> r = controller.lookupByPhone("");

        assertEnvelope(r);
        assertNotFoundData(r.getBody().getData());
        assertEquals("", captor.getValue());
        verifyNoInteractions(accountPort);
    }

    @Test
    void usernameNullNoFullNameFallback() {
        User user = userFixture(null);
        user.setFullName("Budi Santoso");
        when(userPort.findByPhoneNumber(any())).thenReturn(Optional.of(user));
        when(accountPort.findByUserIdAndAllowPhoneLookupTrue(USER_ID))
                .thenReturn(Optional.of(accountFixture("12345")));

        PhoneLookupResponse data = controller.lookupByPhone("0812").getBody().getData();

        assertEquals(true, data.isFound());
        assertNull(data.getAccountName());
    }
}
