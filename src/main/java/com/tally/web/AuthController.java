package com.tally.web;

import com.tally.infrastructure.security.TokenService;
import com.tally.web.dto.ApiDtos.TokenRequest;
import com.tally.web.dto.ApiDtos.TokenResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Password-grant token endpoint for local development and demos. In production, disable it and point the
 * resource server at your identity provider.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth")
@ConditionalOnProperty(prefix = "tally.security", name = "token-endpoint-enabled", havingValue = "true")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final TokenService tokens;

    AuthController(AuthenticationManager authenticationManager, TokenService tokens) {
        this.authenticationManager = authenticationManager;
        this.tokens = tokens;
    }

    @PostMapping("/token")
    @SecurityRequirements
    @Operation(summary = "Exchange username/password for a bearer token")
    TokenResponse token(@Valid @RequestBody TokenRequest request) {
        var authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(request.username(), request.password()));
        var token = tokens.issue(authentication);
        return new TokenResponse(token.value(), "Bearer", token.expiresInSeconds());
    }
}
