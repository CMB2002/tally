package com.tally.web;

import com.tally.application.TransferCommand;
import com.tally.application.TransferService;
import com.tally.domain.Money;
import com.tally.web.dto.ApiDtos.EntryResponse;
import com.tally.web.dto.ApiDtos.TransferRequest;
import com.tally.web.dto.ApiDtos.TransferResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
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

@RestController
@RequestMapping("/api/v1/transfers")
@Tag(name = "Transfers")
@Validated
public class TransferController {

    private final TransferService transfers;

    TransferController(TransferService transfers) {
        this.transfers = transfers;
    }

    @PostMapping
    @PreAuthorize("@accountAccess.owns(authentication, #request.sourceAccountId())")
    @Operation(summary = "Move money between accounts (idempotent)")
    ResponseEntity<TransferResponse> create(
            @RequestHeader(IdempotencySupport.HEADER) @Size(min = 8, max = 100) String idempotencyKey,
            @Valid @RequestBody TransferRequest request,
            Authentication auth) {
        var command = TransferCommand.transfer(
                auth.getName(),
                idempotencyKey,
                request.sourceAccountId(),
                request.targetAccountId(),
                Money.of(request.amount(), request.currency()),
                request.reference());
        return IdempotencySupport.respond(transfers.execute(command));
    }

    @GetMapping("/{id}")
    @PreAuthorize("@accountAccess.canView(authentication, #id)")
    TransferResponse get(@PathVariable UUID id) {
        return TransferResponse.of(transfers.get(id));
    }

    @GetMapping("/{id}/entries")
    @PreAuthorize("@accountAccess.canView(authentication, #id)")
    @Operation(summary = "The two double-entry legs of a transfer")
    List<EntryResponse> entries(@PathVariable UUID id) {
        return transfers.entriesOf(id).stream().map(EntryResponse::of).toList();
    }
}
