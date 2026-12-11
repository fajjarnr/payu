package id.payu.wallet.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import id.payu.api.common.response.ApiResponse;
import id.payu.wallet.application.exception.WalletNotFoundException;
import id.payu.wallet.domain.model.Card;
import id.payu.wallet.domain.model.CardStatus;
import id.payu.wallet.domain.model.Wallet;
import id.payu.wallet.domain.port.in.CardUseCase;
import id.payu.wallet.domain.port.in.WalletUseCase;
import id.payu.wallet.interfaces.dto.CardResponse;
import id.payu.wallet.interfaces.dto.CreateCardRequest;
import id.payu.wallet.interfaces.dto.UpdateCardRequest;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Characterization of CardController (wallet-service).
 *
 * <p>Plain instantiation; Jwt is the @AuthenticationPrincipal parameter
 * (claim account_id, else subject). Bypassed container surface (not claimed):
 * @PreAuthorize, @Valid — CreateCardRequest's @NotBlank/@NotNull/@Positive are
 * bypassed, which is exactly what the both-null create pin exercises.
 *
 * <p>Pinned semantics: ownership is Objects.equals(authenticated, walletOwner)
 * resolved through WalletUseCase.getWallet(card.walletId) — both-null passes,
 * one-null is 403. Absent card diverges: getCardById returns a raw 404
 * CARD_001 body, while freeze/unfreeze/update/delete throw
 * IllegalArgumentException("Card not found: &lt;id&gt;"). CardResponse masks the
 * PAN in getCardNumber() ("**** **** **** " + last4, null/short -> all stars)
 * while getFullCardNumber() exposes the raw stored value; the controller's
 * private maskCardNumber helper is dead code (no call sites) — javadoc note
 * only, serialized JSON is masked at the DTO getter.
 */
class CardControllerTest {

    private CardController controller;
    private CardUseCase cardUseCase;
    private WalletUseCase walletUseCase;

    private static final String OWNER = "acc-owner-1";
    private static final UUID CARD_ID = UUID.fromString("7a1c9e24-5678-4def-abcd-0123456789ab");
    private static final UUID WALLET_ID = UUID.fromString("1b2c3d4e-5678-4abc-9def-0123456789ab");
    private static final String CARD_ID_STR = CARD_ID.toString();

    @BeforeEach
    void setUp() {
        cardUseCase = mock(CardUseCase.class);
        walletUseCase = mock(WalletUseCase.class);
        controller = new CardController(cardUseCase, walletUseCase);
    }

    private Jwt jwt(String accountIdClaim, String subject) {
        Jwt mock = mock(Jwt.class);
        when(mock.getClaimAsString("account_id")).thenReturn(accountIdClaim);
        when(mock.getSubject()).thenReturn(subject);
        return mock;
    }

    private Card card(String cardNumber) {
        return Card.builder()
                .id(CARD_ID)
                .walletId(WALLET_ID)
                .cardNumber(cardNumber)
                .expiryDate("12/28")
                .cardHolderName("Alice")
                .status(CardStatus.ACTIVE)
                .dailyLimit(new BigDecimal("1000.00"))
                .createdAt(LocalDateTime.of(2026, 2, 1, 8, 30))
                .build();
    }

    private void stubWalletOwner(String accountId) {
        Wallet wallet = new Wallet();
        wallet.setAccountId(accountId);
        when(walletUseCase.getWallet(WALLET_ID)).thenReturn(wallet);
    }

    private void assertCardResponse(CardResponse r, String expectedMasked, String expectedFull) {
        assertEquals(CARD_ID, r.getId());
        assertEquals(WALLET_ID, r.getWalletId());
        assertEquals(expectedMasked, r.getCardNumber());
        assertEquals(expectedFull, r.getFullCardNumber());
        assertEquals("12/28", r.getExpiryDate());
        assertEquals("Alice", r.getCardHolderName());
        assertEquals("ACTIVE", r.getStatus());
        assertEquals(new BigDecimal("1000.00"), r.getDailyLimit());
        assertEquals(LocalDateTime.of(2026, 2, 1, 8, 30), r.getCreatedAt());
    }

    // ---------- create ----------

    @Test
    void createCardHappy201LocationAndMaskedNumber() {
        Jwt jwt = jwt(OWNER, null);
        when(cardUseCase.createVirtualCard(OWNER, "Alice", new BigDecimal("1000.00")))
                .thenReturn(card("4111111111111111"));
        CreateCardRequest request = new CreateCardRequest(OWNER, "Alice", new BigDecimal("1000.00"));

        ResponseEntity<ApiResponse<CardResponse>> r = controller.createCard(request, jwt);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        assertEquals("/api/v1/cards/" + CARD_ID, r.getHeaders().getLocation().getPath());
        assertCardResponse(r.getBody().getData(), "**** **** **** 1111", "4111111111111111");
    }

    @Test
    void createCardOtherAccount403AndCreatorNever() {
        Jwt jwt = jwt("acc-other", null);
        CreateCardRequest request = new CreateCardRequest(OWNER, "Alice", new BigDecimal("1000.00"));

        ResponseEntity<ApiResponse<CardResponse>> r = controller.createCard(request, jwt);

        assertEquals(HttpStatus.FORBIDDEN, r.getStatusCode());
        assertEquals("CARD_403", r.getBody().getError().getCode());
        assertEquals("Not authorized to create card for this account",
                r.getBody().getError().getMessage());
        verify(cardUseCase, never()).createVirtualCard(any(), any(), any());
    }

    @Test
    void createCardBothNullPassesBypassingValid() {
        Jwt jwt = jwt(null, null);
        when(cardUseCase.createVirtualCard(null, "Alice", new BigDecimal("1000.00")))
                .thenReturn(card("4111111111111111"));
        CreateCardRequest request = new CreateCardRequest(null, "Alice", new BigDecimal("1000.00"));

        ResponseEntity<ApiResponse<CardResponse>> r = controller.createCard(request, jwt);

        assertEquals(HttpStatus.CREATED, r.getStatusCode());
        verify(cardUseCase).createVirtualCard(null, "Alice", new BigDecimal("1000.00"));
    }

    // ---------- list / getById ----------

    @Test
    void getCardsMismatch403MatchMapsMasked() {
        Jwt other = jwt("acc-other", null);
        ResponseEntity<ApiResponse<List<CardResponse>>> denied = controller.getCards(OWNER, other);
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatusCode());
        assertEquals("Not authorized to access cards for this account",
                denied.getBody().getError().getMessage());
        verify(cardUseCase, never()).getCardsByAccountId(any());

        Jwt jwt = jwt(OWNER, null);
        when(cardUseCase.getCardsByAccountId(OWNER)).thenReturn(List.of(card("4111111111111111")));
        ResponseEntity<ApiResponse<List<CardResponse>>> ok = controller.getCards(OWNER, jwt);
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertCardResponse(ok.getBody().getData().get(0), "**** **** **** 1111", "4111111111111111");
    }

    @Test
    void getCardByIdOwner200Masked() {
        Jwt jwt = jwt(OWNER, null);
        stubWalletOwner(OWNER);
        when(cardUseCase.getCardById(CARD_ID_STR)).thenReturn(Optional.of(card("4111111111111111")));

        ResponseEntity<ApiResponse<CardResponse>> r = controller.getCardById(CARD_ID_STR, jwt);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertCardResponse(r.getBody().getData(), "**** **** **** 1111", "4111111111111111");
        verify(walletUseCase).getWallet(WALLET_ID);
    }

    @Test
    void getCardByIdOtherOwner403Exact() {
        Jwt jwt = jwt("acc-other", null);
        stubWalletOwner(OWNER);
        when(cardUseCase.getCardById(CARD_ID_STR)).thenReturn(Optional.of(card("4111111111111111")));

        ResponseEntity<ApiResponse<CardResponse>> r = controller.getCardById(CARD_ID_STR, jwt);

        assertEquals(HttpStatus.FORBIDDEN, r.getStatusCode());
        assertEquals("CARD_403", r.getBody().getError().getCode());
        assertEquals("Not authorized to access this card", r.getBody().getError().getMessage());
    }

    @Test
    void getCardByIdAbsentRaw404WalletNeverConsulted() {
        Jwt jwt = jwt(OWNER, null);
        when(cardUseCase.getCardById(CARD_ID_STR)).thenReturn(Optional.empty());

        ResponseEntity<ApiResponse<CardResponse>> r = controller.getCardById(CARD_ID_STR, jwt);

        assertEquals(HttpStatus.NOT_FOUND, r.getStatusCode());
        assertEquals("CARD_001", r.getBody().getError().getCode());
        assertEquals("Card not found", r.getBody().getError().getMessage());
        verify(walletUseCase, never()).getWallet(any());
    }

    @Test
    void getCardByIdBothNullPassesNullOwnerDeniedForNamedUser() {
        Jwt anonymous = jwt(null, null);
        stubWalletOwner(null);
        when(cardUseCase.getCardById(CARD_ID_STR)).thenReturn(Optional.of(card("4111111111111111")));

        assertEquals(HttpStatus.OK, controller.getCardById(CARD_ID_STR, anonymous).getStatusCode());

        Jwt named = jwt(OWNER, null);
        ResponseEntity<ApiResponse<CardResponse>> denied = controller.getCardById(CARD_ID_STR, named);
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatusCode());
    }

    @Test
    void getCardByIdWalletNotFoundPropagates() {
        Jwt jwt = jwt(OWNER, null);
        when(walletUseCase.getWallet(WALLET_ID)).thenThrow(new WalletNotFoundException("wallet missing"));
        when(cardUseCase.getCardById(CARD_ID_STR)).thenReturn(Optional.of(card("4111111111111111")));

        assertThrows(WalletNotFoundException.class, () -> controller.getCardById(CARD_ID_STR, jwt));
    }

    @Test
    void nullCardNumberRendersAllStarsMask() {
        Jwt jwt = jwt(OWNER, null);
        stubWalletOwner(OWNER);
        when(cardUseCase.getCardById(CARD_ID_STR)).thenReturn(Optional.of(card(null)));

        ResponseEntity<ApiResponse<CardResponse>> r = controller.getCardById(CARD_ID_STR, jwt);

        assertEquals("**** **** **** ****", r.getBody().getData().getCardNumber());
        assertEquals(null, r.getBody().getData().getFullCardNumber());
    }

    // ---------- freeze / unfreeze ----------

    @Test
    void freezeHappy200AndAbsentThrowsIaeWithExactMessage() {
        Jwt jwt = jwt(OWNER, null);
        stubWalletOwner(OWNER);
        when(cardUseCase.getCardById(CARD_ID_STR)).thenReturn(Optional.of(card("4111111111111111")));

        assertEquals(HttpStatus.OK, controller.freezeCard(CARD_ID_STR, jwt).getStatusCode());
        verify(cardUseCase).freezeCard(CARD_ID_STR);

        when(cardUseCase.getCardById("absent-id")).thenReturn(Optional.empty());
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.freezeCard("absent-id", jwt));
        assertEquals("Card not found: absent-id", thrown.getMessage());
        verify(cardUseCase, org.mockito.Mockito.times(1)).freezeCard(any());
    }

    @Test
    void freezeOtherOwner403MutatorNever() {
        Jwt other = jwt("acc-other", null);
        stubWalletOwner(OWNER);
        when(cardUseCase.getCardById(CARD_ID_STR)).thenReturn(Optional.of(card("4111111111111111")));

        ResponseEntity<ApiResponse<Void>> r = controller.freezeCard(CARD_ID_STR, other);

        assertEquals(HttpStatus.FORBIDDEN, r.getStatusCode());
        assertEquals("Not authorized to freeze this card", r.getBody().getError().getMessage());
        verify(cardUseCase, never()).freezeCard(any());
    }

    @Test
    void unfreezeHappyAndDeniedMessage() {
        Jwt jwt = jwt(OWNER, null);
        stubWalletOwner(OWNER);
        when(cardUseCase.getCardById(CARD_ID_STR)).thenReturn(Optional.of(card("4111111111111111")));
        assertEquals(HttpStatus.OK, controller.unfreezeCard(CARD_ID_STR, jwt).getStatusCode());
        verify(cardUseCase).unfreezeCard(CARD_ID_STR);

        Jwt other = jwt("acc-other", null);
        ResponseEntity<ApiResponse<Void>> denied = controller.unfreezeCard(CARD_ID_STR, other);
        assertEquals("Not authorized to unfreeze this card", denied.getBody().getError().getMessage());
        verify(cardUseCase, org.mockito.Mockito.times(1)).unfreezeCard(any());
    }

    // ---------- update / delete ----------

    @Test
    void updateCardCaptorLimitAndAbsentIae() {
        Jwt jwt = jwt(OWNER, null);
        stubWalletOwner(OWNER);
        when(cardUseCase.getCardById(CARD_ID_STR)).thenReturn(Optional.of(card("4111111111111111")));
        when(cardUseCase.updateCardLimit(CARD_ID_STR, new BigDecimal("5000.00")))
                .thenReturn(card("4111111111111111"));

        ResponseEntity<ApiResponse<CardResponse>> r =
                controller.updateCard(CARD_ID_STR, new UpdateCardRequest(new BigDecimal("5000.00")), jwt);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertCardResponse(r.getBody().getData(), "**** **** **** 1111", "4111111111111111");
        verify(cardUseCase).updateCardLimit(CARD_ID_STR, new BigDecimal("5000.00"));

        when(cardUseCase.getCardById("absent-id")).thenReturn(Optional.empty());
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.updateCard("absent-id", new UpdateCardRequest(BigDecimal.ONE), jwt));
        assertEquals("Card not found: absent-id", thrown.getMessage());
        verify(cardUseCase, org.mockito.Mockito.times(1)).updateCardLimit(any(), any());
    }

    @Test
    void updateCardOtherOwner403UpdaterNever() {
        Jwt other = jwt("acc-other", null);
        stubWalletOwner(OWNER);
        when(cardUseCase.getCardById(CARD_ID_STR)).thenReturn(Optional.of(card("4111111111111111")));

        ResponseEntity<ApiResponse<CardResponse>> r = controller.updateCard(
                CARD_ID_STR, new UpdateCardRequest(new BigDecimal("5000.00")), other);

        assertEquals(HttpStatus.FORBIDDEN, r.getStatusCode());
        assertEquals("Not authorized to update this card", r.getBody().getError().getMessage());
        verify(cardUseCase, never()).updateCardLimit(any(), any());
    }

    @Test
    void deleteCardBodyMapOfClosedAndId() {
        Jwt jwt = jwt(OWNER, null);
        stubWalletOwner(OWNER);
        when(cardUseCase.getCardById(CARD_ID_STR)).thenReturn(Optional.of(card("4111111111111111")));

        ResponseEntity<ApiResponse<Map<String, Object>>> r = controller.deleteCard(CARD_ID_STR, jwt);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertEquals(Map.of("status", "CLOSED", "cardId", CARD_ID_STR), r.getBody().getData());
        verify(cardUseCase).closeCard(CARD_ID_STR);
    }

    @Test
    void deleteCardOtherOwner403CloserNeverAndAbsentIae() {
        Jwt other = jwt("acc-other", null);
        stubWalletOwner(OWNER);
        when(cardUseCase.getCardById(CARD_ID_STR)).thenReturn(Optional.of(card("4111111111111111")));

        ResponseEntity<ApiResponse<Map<String, Object>>> denied = controller.deleteCard(CARD_ID_STR, other);
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatusCode());
        assertEquals("Not authorized to delete this card", denied.getBody().getError().getMessage());
        verify(cardUseCase, never()).closeCard(any());

        Jwt jwt = jwt(OWNER, null);
        when(cardUseCase.getCardById("absent-id")).thenReturn(Optional.empty());
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> controller.deleteCard("absent-id", jwt));
        assertEquals("Card not found: absent-id", thrown.getMessage());
    }
}
