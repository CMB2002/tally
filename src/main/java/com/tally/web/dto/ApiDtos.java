package com.tally.web.dto;

import com.tally.domain.Account;
import com.tally.domain.AccountStatus;
import com.tally.domain.EntryDirection;
import com.tally.domain.LedgerEntry;
import com.tally.domain.Transfer;
import com.tally.domain.TransferKind;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/**
 * Request/response contracts. Monetary amounts are serialised as strings so no JSON client ever rounds them
 * through a binary floating-point type.
 */
public final class ApiDtos {

    private ApiDtos() {}

    private static final String CURRENCY = "[A-Z]{3}";

    // ------------------------------------------------------------------ requests

    public record TokenRequest(@NotBlank String username, @NotBlank String password) {}

    public record OpenAccountRequest(
            @NotNull @Pattern(regexp = CURRENCY, message = "must be an ISO-4217 code") String currency) {}

    public record TransferRequest(
            @NotNull UUID sourceAccountId,
            @NotNull UUID targetAccountId,
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 15, fraction = 4)
                    @Schema(type = "string", example = "25.00") BigDecimal amount,
            @NotNull @Pattern(regexp = CURRENCY, message = "must be an ISO-4217 code") String currency,
            @Size(max = 140) String reference) {}

    public record FundsRequest(
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 15, fraction = 4)
                    @Schema(type = "string", example = "100.00") BigDecimal amount,
            @Size(max = 140) String reference) {}

    // ----------------------------------------------------------------- responses

    public record TokenResponse(String accessToken, String tokenType, long expiresIn) {}

    public record AccountResponse(
            UUID id, String owner, String currency, String balance, AccountStatus status, Instant createdAt) {

        public static AccountResponse of(Account a) {
            return new AccountResponse(
                    a.id(), a.owner(), a.currency(), a.balance().amount().toPlainString(), a.status(), a.createdAt());
        }
    }

    public record TransferResponse(
            UUID id,
            TransferKind kind,
            UUID sourceAccountId,
            UUID targetAccountId,
            String amount,
            String currency,
            String reference,
            Instant createdAt) {

        public static TransferResponse of(Transfer t) {
            return new TransferResponse(
                    t.id(),
                    t.kind(),
                    t.sourceAccountId(),
                    t.targetAccountId(),
                    t.amount().amount().toPlainString(),
                    t.amount().currencyCode(),
                    t.reference(),
                    t.createdAt());
        }
    }

    public record EntryResponse(
            UUID id, UUID transferId, EntryDirection direction, String amount, String balanceAfter, Instant createdAt) {

        public static EntryResponse of(LedgerEntry e) {
            return new EntryResponse(
                    e.id(),
                    e.transferId(),
                    e.direction(),
                    e.amount().amount().toPlainString(),
                    e.balanceAfter().amount().toPlainString(),
                    e.createdAt());
        }
    }

    /** Stable page envelope (Spring's PageImpl JSON shape is not a supported API contract). */
    public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages) {

        public static <S, T> PageResponse<T> of(Page<S> page, Function<S, T> mapper) {
            return new PageResponse<>(
                    page.getContent().stream().map(mapper).toList(),
                    page.getNumber(),
                    page.getSize(),
                    page.getTotalElements(),
                    page.getTotalPages());
        }
    }
}
