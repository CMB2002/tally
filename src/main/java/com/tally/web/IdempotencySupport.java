package com.tally.web;

import com.tally.application.TransferResult;
import com.tally.web.dto.ApiDtos.TransferResponse;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Response conventions for idempotent POSTs (modelled on the IETF Idempotency-Key draft). */
final class IdempotencySupport {

    static final String HEADER = "Idempotency-Key";
    static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private IdempotencySupport() {}

    /** 201 + Location for a new posting; 200 + Idempotent-Replayed for a retry. */
    static ResponseEntity<TransferResponse> respond(TransferResult result) {
        TransferResponse body = TransferResponse.of(result.transfer());
        URI location = URI.create("/api/v1/transfers/" + body.id());
        if (result.replayed()) {
            return ResponseEntity.status(HttpStatus.OK)
                    .header(REPLAYED_HEADER, "true")
                    .location(location)
                    .body(body);
        }
        return ResponseEntity.created(location).body(body);
    }
}
