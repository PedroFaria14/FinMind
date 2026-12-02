package com.lumora.adapters.in.rest.finance;

import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.lumora.application.auth.AuthService;
import com.lumora.application.finance.*;
import com.lumora.domain.finance.FinanceFailure;
import com.lumora.domain.finance.TransactionType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import static com.lumora.adapters.in.rest.finance.FinanceViews.*;

@RestController
public class FinanceController {
    private final FinanceService finance;
    private final AuthService auth;

    public FinanceController(FinanceService finance, AuthService auth) { this.finance = finance; this.auth = auth; }

    @PostMapping("/api/wallets")
    @ResponseStatus(HttpStatus.CREATED)
    WalletView createWallet(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody WalletInput input) {
        return WalletView.from(finance.createWallet(owner(jwt), input.name()));
    }

    @GetMapping("/api/wallets")
    PageResult<WalletView> wallets(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "20") int size) {
        return finance.wallets(owner(jwt), new PageRequest(page, size)).map(WalletView::from);
    }

    @GetMapping("/api/wallets/{id}")
    WalletView wallet(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return WalletView.from(finance.wallet(owner(jwt), id));
    }

    @PostMapping("/api/categories")
    @ResponseStatus(HttpStatus.CREATED)
    CategoryView createCategory(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CategoryInput input) {
        return CategoryView.from(finance.createCategory(owner(jwt), input.name(), input.type()));
    }

    @GetMapping("/api/categories")
    PageResult<CategoryView> categories(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) TransactionType type,
                                      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return finance.categories(owner(jwt), type, new PageRequest(page, size)).map(CategoryView::from);
    }

    @PostMapping("/api/transactions")
    ResponseEntity<TransactionView> createTransaction(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "Idempotency-Key", required = false) String key, @Valid @RequestBody TransactionInput input) {
        var result = finance.post(owner(jwt), key(key), input.walletId(), input.categoryId(), input.type(), input.amount(),
                occurrence(input.occurredAt()), input.description());
        var view = TransactionView.from(result.view());
        return ResponseEntity.created(URI.create("/api/transactions/" + view.id()))
                .header("Idempotency-Replayed", Boolean.toString(result.replayed())).body(view);
    }

    @GetMapping("/api/transactions/{id}")
    TransactionView transaction(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return TransactionView.from(finance.entry(owner(jwt), id));
    }

    @GetMapping("/api/transactions")
    PageResult<TransactionView> statement(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) UUID walletId, @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) TransactionType type, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var filter = new StatementFilter(walletId, categoryId, type, date(from, "from"), date(to, "to"));
        return finance.entries(owner(jwt), filter, new PageRequest(page, size)).map(TransactionView::from);
    }

    private UUID owner(Jwt jwt) { return auth.currentUser(UUID.fromString(jwt.getSubject())).id(); }

    private static UUID key(String value) {
        try {
            var parsed = UUID.fromString(value);
            if (parsed.toString().equalsIgnoreCase(value)) return parsed;
        } catch (RuntimeException ignored) { /* Only the field identifier is exposed. */ }
        throw FinanceFailure.invalid("Idempotency-Key", FinanceFailure.Rule.KEY);
    }

    private static Instant date(String value, String field) {
        if (value == null) return null;
        try { return occurrence(OffsetDateTime.parse(value)); }
        catch (RuntimeException exception) { throw FinanceFailure.invalid(field, FinanceFailure.Rule.DATE); }
    }

    private static Instant occurrence(OffsetDateTime value) {
        if (value == null || value.getYear() < 1 || value.getYear() > 9999) {
            throw FinanceFailure.invalid("occurredAt", FinanceFailure.Rule.DATE);
        }
        var result = value.toInstant();
        int utcYear = result.atOffset(java.time.ZoneOffset.UTC).getYear();
        if (utcYear < 1 || utcYear > 9999) throw FinanceFailure.invalid("occurredAt", FinanceFailure.Rule.DATE);
        return result;
    }

    public record WalletInput(@NotBlank @Size(max = 80) String name) {
        public WalletInput { if (name != null) name = name.strip(); }
        @Override public String toString() { return "WalletInput[redacted]"; }
    }
    public record CategoryInput(@NotBlank @Size(max = 80) String name, @NotNull TransactionType type) {
        public CategoryInput { if (name != null) name = name.strip(); }
        @Override public String toString() { return "CategoryInput[redacted]"; }
    }
    public record TransactionInput(@NotNull UUID walletId, @NotNull UUID categoryId, @NotNull TransactionType type,
            @NotNull @JsonDeserialize(using = StrictDecimalString.class) String amount,
            @NotNull OffsetDateTime occurredAt, @Size(max = 280) String description) {
        @Override public String toString() { return "TransactionInput[redacted]"; }
    }
}
