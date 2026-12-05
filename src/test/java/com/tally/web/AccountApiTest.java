package com.tally.web;

import static com.tally.support.Fixtures.admin;
import static com.tally.support.Fixtures.user;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tally.domain.Account;
import com.tally.support.Fixtures;
import com.tally.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class AccountApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    Fixtures fixtures;

    @Test
    void opensAccountForCaller() throws Exception {
        String owner = Fixtures.uniqueOwner("open");
        mvc.perform(post("/api/v1/accounts")
                        .with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"GBP\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith("http://localhost/api/v1/accounts/")))
                .andExpect(jsonPath("$.owner").value(owner))
                .andExpect(jsonPath("$.currency").value("GBP"))
                .andExpect(jsonPath("$.balance").value("0.00"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void validatesRequestBodyWithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/accounts")
                        .with(user("v"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"usd\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.type").value("https://tally.dev/problems/invalid-request"))
                .andExpect(jsonPath("$.errors[0].field").value("currency"));
    }

    @Test
    void rejectsUnknownJsonFields() throws Exception {
        mvc.perform(post("/api/v1/accounts")
                        .with(user("v"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"USD\",\"balance\":\"1000000\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCurrenciesWithoutTreasury() throws Exception {
        mvc.perform(post("/api/v1/accounts")
                        .with(user("v"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\":\"CHF\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type").value("https://tally.dev/problems/unsupported-currency"));
    }

    @Test
    void ownersSeeTheirAccountsOthersAreForbidden() throws Exception {
        String owner = Fixtures.uniqueOwner("own");
        Account account = fixtures.account(owner, "USD");

        mvc.perform(get("/api/v1/accounts/{id}", account.id()).with(user(owner))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/accounts/{id}", account.id()).with(user("mallory")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value("https://tally.dev/problems/forbidden"));
        mvc.perform(get("/api/v1/accounts/{id}", account.id()).with(admin())).andExpect(status().isOk());
    }

    @Test
    void unknownAccountIsForbiddenForUsersButNotFoundForAdmins() throws Exception {
        String id = "11111111-2222-3333-4444-555555555555";
        mvc.perform(get("/api/v1/accounts/{id}", id).with(user("probe"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/accounts/{id}", id).with(admin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://tally.dev/problems/account-not-found"));
    }

    @Test
    void listsOnlyOwnAccountsWithPagination() throws Exception {
        String owner = Fixtures.uniqueOwner("list");
        fixtures.account(owner, "USD");
        fixtures.account(owner, "EUR");
        fixtures.account(owner, "GBP");
        fixtures.account(Fixtures.uniqueOwner("other"), "USD");

        mvc.perform(get("/api/v1/accounts").param("size", "2").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void requiresAuthentication() throws Exception {
        mvc.perform(get("/api/v1/accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("WWW-Authenticate"));
    }

    @Test
    void freezeIsAdminOnly() throws Exception {
        String owner = Fixtures.uniqueOwner("frz");
        Account account = fixtures.account(owner, "USD");

        mvc.perform(post("/api/v1/accounts/{id}/freeze", account.id()).with(user(owner)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/accounts/{id}/freeze", account.id()).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));
        mvc.perform(post("/api/v1/accounts/{id}/freeze", account.id()).with(admin()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://tally.dev/problems/invalid-state-transition"));
        mvc.perform(post("/api/v1/accounts/{id}/unfreeze", account.id()).with(admin()))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void propagatesRequestIdIntoResponsesAndProblems() throws Exception {
        mvc.perform(get("/api/v1/accounts/{id}", "11111111-2222-3333-4444-555555555555")
                        .with(admin())
                        .header("X-Request-Id", "trace-abc-123"))
                .andExpect(header().string("X-Request-Id", "trace-abc-123"))
                .andExpect(jsonPath("$.requestId").value("trace-abc-123"));

        mvc.perform(get("/api/v1/accounts").with(user("x")).header("X-Request-Id", "bad id\nINJECT"))
                .andExpect(header().string("X-Request-Id", org.hamcrest.Matchers.not("bad id\nINJECT")));
    }
}
