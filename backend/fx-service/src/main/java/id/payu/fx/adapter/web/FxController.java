package id.payu.fx.adapter.web;

import id.payu.api.common.response.ApiResponse;
import id.payu.fx.application.service.FxConversionService;
import id.payu.fx.application.service.FxRateService;
import id.payu.fx.domain.model.FxConversion;
import id.payu.fx.domain.model.FxRate;
import id.payu.fx.interfaces.dto.ConvertCurrencyRequest;
import id.payu.fx.interfaces.dto.FxConversionResponse;
import id.payu.fx.interfaces.dto.FxRateResponse;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import id.payu.commons.idempotency.Idempotent;
import id.payu.security.annotation.Audited;
import id.payu.security.annotation.AuditLevel;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import id.payu.security.annotation.AuditOperation;

@RestController
@RequestMapping("/v1")
@Tag(name = "Foreign Exchange", description = "FX rate queries and currency conversion APIs")
@SecurityRequirement(name = "bearerAuth")
public class FxController extends BaseController {

    private final FxRateService fxRateService;
    private final FxConversionService fxConversionService;
    private final Counter rateQueryCounter;
    private final Counter conversionCounter;
    private final Timer conversionTimer;

    public FxController(FxRateService fxRateService,
                       FxConversionService fxConversionService,
                       MeterRegistry meterRegistry) {
        this.fxRateService = fxRateService;
        this.fxConversionService = fxConversionService;
        this.rateQueryCounter = Counter.builder("fx.rate.queries")
                .description("Number of FX rate queries")
                .register(meterRegistry);
        this.conversionCounter = Counter.builder("fx.conversions")
                .description("Number of FX conversions")
                .register(meterRegistry);
        this.conversionTimer = Timer.builder("fx.conversion.duration")
                .description("FX conversion duration")
                .register(meterRegistry);
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "FX service status", description = "Returns FX service health and available endpoints")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getFxStatus() {
        return ResponseEntity.ok(ApiResponse.success(Map.of(
                "service", "fx-service",
                "status", "UP",
                "version", "1.0.0"
        )));
    }

    @GetMapping("/rates/{fromCurrency}/{toCurrency}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get current FX rate", description = "Retrieve the current exchange rate between two currencies")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "FX rate retrieved successfully",
            content = @Content(schema = @Schema(implementation = FxRateResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "FX rate not found for currency pair")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Unauthorized")
    public ResponseEntity<ApiResponse<FxRateResponse>> getCurrentRate(
            @Parameter(description = "Source currency code (e.g., USD)", required = true) @PathVariable String fromCurrency,
            @Parameter(description = "Target currency code (e.g., IDR)", required = true) @PathVariable String toCurrency) {

        rateQueryCounter.increment();
        FxRate rate = fxRateService.getCurrentRate(fromCurrency, toCurrency);
        return ok(toResponse(rate));
    }

    @GetMapping("/rates")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get all FX rates", description = "Retrieve all available exchange rates")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "FX rates retrieved successfully",
            content = @Content(schema = @Schema(implementation = FxRateResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Unauthorized")
    public ResponseEntity<ApiResponse<List<FxRateResponse>>> getAllRates() {
        List<FxRate> rates = fxRateService.getAllRates();
        List<FxRateResponse> responses = rates.stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
        return ok(responses);
    }

    @PostMapping("/conversions/estimate")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Estimate conversion", description = "Get a conversion estimate without executing the transaction")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Conversion estimate retrieved successfully",
            content = @Content(schema = @Schema(implementation = FxConversionResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid request")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "FX rate not found")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Unauthorized")
    public ResponseEntity<ApiResponse<FxConversionResponse>> estimateConversion(
            @Valid @RequestBody ConvertCurrencyRequest request) {

        rateQueryCounter.increment();
        FxConversion conversion = fxConversionService.estimateConversion(
                FxConversion.builder()
                        .fromCurrency(request.getFromCurrency())
                        .toCurrency(request.getToCurrency())
                        .fromAmount(request.getAmount())
                        .build());

        return ok(toResponse(conversion));
    }

    @PostMapping("/conversions")
    @Idempotent(required = true)
    @PreAuthorize("isAuthenticated()")
    @Audited(
            operation = id.payu.security.annotation.AuditOperation.TRANSFER,
            entityType = "FxConversion",
            maskData = true,
            level = AuditLevel.INFO
    )
    @Operation(summary = "Create conversion", description = "Execute a currency conversion transaction")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "Conversion executed successfully",
            content = @Content(schema = @Schema(implementation = FxConversionResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid request - insufficient balance or validation error")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "FX rate not found")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Unauthorized")
    public ResponseEntity<ApiResponse<FxConversionResponse>> createConversion(
            @Valid @RequestBody ConvertCurrencyRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        conversionCounter.increment();

        return conversionTimer.record(() -> {
            // BUG-AUTH-013: 'account_id' claim with 'sub' fallback.
            String accountId = jwt.getClaimAsString("account_id");
            if (accountId == null) {
                accountId = jwt.getSubject();
            }

            FxConversion conversion = fxConversionService.createConversion(
                    FxConversion.builder()
                            .accountId(accountId)
                            .fromCurrency(request.getFromCurrency())
                            .toCurrency(request.getToCurrency())
                            .fromAmount(request.getAmount())
                            .build());

            conversion.markCompleted();

            URI location = ServletUriComponentsBuilder
                    .fromCurrentRequest()
                    .path("/{conversionId}")
                    .buildAndExpand(conversion.getId())
                    .toUri();

            return created(toResponse(conversion), location.toString());
        });
    }

    @GetMapping("/conversions/{conversionId}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get conversion by ID", description = "Retrieve conversion transaction details")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Conversion found",
            content = @Content(schema = @Schema(implementation = FxConversionResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Forbidden - cannot access another user's conversion")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Conversion not found")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Unauthorized")
    public ResponseEntity<ApiResponse<FxConversionResponse>> getConversion(
            @Parameter(description = "Conversion ID", required = true) @PathVariable UUID conversionId,
            @AuthenticationPrincipal Jwt jwt) {

        String accountId = jwt.getClaimAsString("account_id");
        if (accountId == null) {
            accountId = jwt.getSubject();
        }
        FxConversion conversion = fxConversionService.getConversion(conversionId);

        if (!conversion.getAccountId().equals(accountId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error("FX_403", "Cannot access another user's conversion"));
        }

        return ok(toResponse(conversion));
    }

    @GetMapping("/conversions")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get user conversions", description = "Retrieve all conversion transactions for the authenticated user")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Conversions retrieved successfully",
            content = @Content(schema = @Schema(implementation = FxConversionResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Unauthorized")
    public ResponseEntity<ApiResponse<List<FxConversionResponse>>> getConversions(
            @AuthenticationPrincipal Jwt jwt) {

        // BUG-AUTH-013: 'account_id' claim with 'sub' fallback (FX-LIST-CLAIM-NO-FALLBACK-001).
        String accountId = jwt.getClaimAsString("account_id");
        if (accountId == null) {
            accountId = jwt.getSubject();
        }
        List<FxConversion> conversions = fxConversionService.getConversionsByAccount(accountId);

        List<FxConversionResponse> responses = conversions.stream()
                .map(this::toResponse)
                .collect(Collectors.toList());

        return ok(responses);
    }

    @PostMapping("/conversions/{conversionId}/reverse")
    @Idempotent(required = true)
    @PreAuthorize("isAuthenticated()")
    @Audited(
            operation = id.payu.security.annotation.AuditOperation.OTHER,
            entityType = "FxConversion",
            maskData = true,
            level = AuditLevel.WARN
    )
    @Operation(summary = "Reverse conversion", description = "Reverse a previously executed currency conversion")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Conversion reversed successfully",
            content = @Content(schema = @Schema(implementation = FxConversionResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Forbidden - cannot reverse another user's conversion")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Conversion not found")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Unauthorized")
    public ResponseEntity<ApiResponse<FxConversionResponse>> reverseConversion(
            @Parameter(description = "Conversion ID", required = true) @PathVariable UUID conversionId,
            @AuthenticationPrincipal Jwt jwt) {

        // BUG-AUTH-013: 'account_id' claim with 'sub' fallback.
        String accountId = jwt.getClaimAsString("account_id");
        if (accountId == null) {
            accountId = jwt.getSubject();
        }
        FxConversion conversion = fxConversionService.getConversion(conversionId);

        if (!conversion.getAccountId().equals(accountId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error("FX_403", "Cannot reverse another user's conversion"));
        }

        fxConversionService.reverseConversion(conversionId);
        FxConversion updatedConversion = fxConversionService.getConversion(conversionId);
        return ok(toResponse(updatedConversion));
    }

    private FxRateResponse toResponse(FxRate rate) {
        FxRateResponse response = new FxRateResponse();
        response.setId(rate.getId());
        response.setFromCurrency(rate.getFromCurrency());
        response.setToCurrency(rate.getToCurrency());
        response.setRate(rate.getRate());
        response.setInverseRate(rate.getInverseRate());
        response.setValidFrom(rate.getValidFrom());
        response.setValidUntil(rate.getValidUntil());
        response.setSource(rate.getSource());
        response.setObservedAt(rate.getObservedAt());
        return response;
    }

    private FxConversionResponse toResponse(FxConversion conversion) {
        FxConversionResponse response = new FxConversionResponse();
        response.setId(conversion.getId());
        response.setAccountId(conversion.getAccountId());
        response.setFromCurrency(conversion.getFromCurrency());
        response.setToCurrency(conversion.getToCurrency());
        response.setFromAmount(conversion.getFromAmount());
        response.setToAmount(conversion.getToAmount());
        response.setExchangeRate(conversion.getExchangeRate());
        response.setFee(conversion.getFee());
        response.setEffectiveAmount(conversion.getEffectiveAmount());
        response.setConversionDate(conversion.getConversionDate());
        response.setStatus(conversion.getStatus().name());
        return response;
    }

    @ExceptionHandler(id.payu.fx.application.service.FxRateNotFoundException.class)
    public ResponseEntity<ApiResponse<Object>> handleFxRateNotFound(
            id.payu.fx.application.service.FxRateNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error("FX_404", ex.getMessage()));
    }

    @ExceptionHandler(id.payu.fx.application.service.FxConversionNotFoundException.class)
    public ResponseEntity<ApiResponse<Object>> handleFxConversionNotFound(
            id.payu.fx.application.service.FxConversionNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error("FX_CONV_404", ex.getMessage()));
    }
}
