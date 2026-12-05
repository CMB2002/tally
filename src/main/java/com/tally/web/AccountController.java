package com.tally.web;

import com.tally.application.AccountService;
import com.tally.application.TransferCommand;
import com.tally.application.TransferService;
import com.tally.domain.Account;
import com.tally.domain.Money;
import com.tally.web.dto.ApiDtos.AccountResponse;
import com.tally.web.dto.ApiDtos.EntryResponse;
import com.tally.web.dto.ApiDtos.FundsRequest;
import com.tally.web.dto.ApiDtos.OpenAccountRequest;
import com.tally.web.dto.ApiDtos.PageResponse;
import com.tally.web.dto.ApiDtos.TransferResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts")
@Validated
public class AccountController {

    private final AccountService accounts;
    private final TransferService transfers;

    AccountController(AccountService accounts, TransferService transfers) {
        this.accounts = accounts;
        this.transfers = transfers;
    }

    @PostMapping
    @Operation(summary = "Open an account for the calling user")
    ResponseEntity<AccountResponse> open(@Valid @RequestBody OpenAccountRequest request, Authentication auth) {
        Account account = accounts.open(auth.getName(), request.currency());
        var location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(account.id())
                .toUri();
        return ResponseEntity.created(location).body(AccountResponse.of(account));
    }

    @GetMapping
    @Operation(summary = "List accounts (own accounts, or all accounts for admins)")
    PageResponse<AccountResponse> list(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
            Authentication auth) {
        var page = auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))
                ? accounts.listAll(pageable)
                : accounts.listOwnedBy(auth.getName(), pageable);
        return PageResponse.of(page, AccountResponse::of);
    }

    @GetMapping("/{id}")
    @PreAuthorize("@accountAccess.owns(authentication, #id)")
    AccountResponse get(@PathVariable UUID id) {
        return AccountResponse.of(accounts.get(id));
    }

    @GetMapping("/{id}/entries")
    @PreAuthorize("@accountAccess.owns(authentication, #id)")
    @Operation(summary = "Account statement, newest first")
    PageResponse<EntryResponse> statement(@PathVariable UUID id, @PageableDefault(size = 50) Pageable pageable) {
        return PageResponse.of(accounts.statement(id, pageable), EntryResponse::of);
    }

    @PostMapping("/{id}/freeze")
    @PreAuthorize("hasRole('ADMIN')")
    AccountResponse freeze(@PathVariable UUID id) {
        return AccountResponse.of(accounts.freeze(id));
    }

    @PostMapping("/{id}/unfreeze")
    @PreAuthorize("hasRole('ADMIN')")
    AccountResponse unfreeze(@PathVariable UUID id) {
        return AccountResponse.of(accounts.unfreeze(id));
    }

    @PostMapping("/{id}/deposits")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Credit an account from the treasury (idempotent)")
    ResponseEntity<TransferResponse> deposit(
            @PathVariable UUID id,
            @RequestHeader(IdempotencySupport.HEADER) @Size(min = 8, max = 100) String idempotencyKey,
            @Valid @RequestBody FundsRequest request,
            Authentication auth) {
        Money amount = Money.of(request.amount(), accounts.get(id).currency());
        var result = transfers.execute(
                TransferCommand.deposit(auth.getName(), idempotencyKey, id, amount, request.reference()));
        return IdempotencySupport.respond(result);
    }

    @PostMapping("/{id}/withdrawals")
    @PreAuthorize("@accountAccess.owns(authentication, #id)")
    @Operation(summary = "Debit an account to the treasury (idempotent)")
    ResponseEntity<TransferResponse> withdraw(
            @PathVariable UUID id,
            @RequestHeader(IdempotencySupport.HEADER) @Size(min = 8, max = 100) String idempotencyKey,
            @Valid @RequestBody FundsRequest request,
            Authentication auth) {
        Money amount = Money.of(request.amount(), accounts.get(id).currency());
        var result = transfers.execute(
                TransferCommand.withdrawal(auth.getName(), idempotencyKey, id, amount, request.reference()));
        return IdempotencySupport.respond(result);
    }
}
