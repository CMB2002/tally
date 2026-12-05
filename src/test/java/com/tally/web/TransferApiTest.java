package com.tally.web;

import static com.tally.support.Fixtures.admin;
import static com.tally.support.Fixtures.user;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tally.domain.Account;
import com.tally.support.Fixtures;
import com.tally.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class TransferApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    Fixtures fixtures;

    private ResultActions transfer(String caller, String key, UUID from, UUID to, String amount, String currency)
            throws Exception {
        return mvc.perform(post("/api/v1/transfers")
                .with(user(caller))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourceAccountId":"%s","targetAccountId":"%s","amount":%s,"currency":"%s","reference":"rent"}
                        """.formatted(from, to, amount, currency)));
    }

    @Test
    void postsTransferAndBothLegs() throws Exception {
        String alice = Fixtures.uniqueOwner("alice");
        Account from = fixtures.fundedAccount(alice, "100.00", "USD");
        Account to = fixtures.account(Fixtures.uniqueOwner("bob"), "USD");

        String body = transfer(alice, Fixtures.key(), from.id(), to.id(), "25.50", "USD")
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.kind").value("TRANSFER"))
                .andExpect(jsonPath("$.amount").value("25.50"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String transferId = JsonPath.read(body, "$.id");

        mvc.perform(get("/api/v1/accounts/{id}", from.id()).with(user(alice)))
                .andExpect(jsonPath("$.balance").value("74.50"));
        mvc.perform(get("/api/v1/transfers/{id}/entries", transferId).with(user(alice)))
                .andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(get("/api/v1/accounts/{id}/entries", from.id()).with(user(alice)))
                .andExpect(jsonPath("$.items[0].direction").value("DEBIT"))
                .andExpect(jsonPath("$.items[0].balanceAfter").value("74.50"))
                .andExpect(jsonPath("$.items[1].direction").value("CREDIT"));
    }

    @Test
    void retriesWithSameKeyAreReplayedNotReposted() throws Exception {
        String alice = Fixtures.uniqueOwner("alice");
        Account from = fixtures.fundedAccount(alice, "100.00", "USD");
        Account to = fixtures.account(alice, "USD");
        String key = Fixtures.key();

        String first = transfer(alice, key, from.id(), to.id(), "10", "USD")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        transfer(alice, key, from.id(), to.id(), "10", "USD")
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(JsonPath.<String>read(first, "$.id")));

        mvc.perform(get("/api/v1/accounts/{id}", from.id()).with(user(alice)))
                .andExpect(jsonPath("$.balance").value("90.00"));

        transfer(alice, key, from.id(), to.id(), "11", "USD")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type").value("https://tally.dev/problems/idempotency-key-reused"));
    }

    @Test
    void enforcesBusinessRules() throws Exception {
        String alice = Fixtures.uniqueOwner("alice");
        Account usd = fixtures.fundedAccount(alice, "5.00", "USD");
        Account usd2 = fixtures.account(alice, "USD");
        Account eur = fixtures.account(alice, "EUR");

        transfer(alice, Fixtures.key(), usd.id(), usd2.id(), "5.01", "USD")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type").value("https://tally.dev/problems/insufficient-funds"));
        transfer(alice, Fixtures.key(), usd.id(), eur.id(), "1", "USD")
                .andExpect(jsonPath("$.type").value("https://tally.dev/problems/currency-mismatch"));
        transfer(alice, Fixtures.key(), usd.id(), usd.id(), "1", "USD")
                .andExpect(jsonPath("$.type").value("https://tally.dev/problems/same-account"));
        transfer(alice, Fixtures.key(), usd.id(), usd2.id(), "1.001", "USD")
                .andExpect(status().isBadRequest());
        transfer(alice, Fixtures.key(), usd.id(), usd2.id(), "-1", "USD")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("amount"));
    }

    @Test
    void frozenAccountsCannotTransact() throws Exception {
        String alice = Fixtures.uniqueOwner("alice");
        Account from = fixtures.fundedAccount(alice, "5.00", "USD");
        Account to = fixtures.account(alice, "USD");
        mvc.perform(post("/api/v1/accounts/{id}/freeze", to.id()).with(admin())).andExpect(status().isOk());

        transfer(alice, Fixtures.key(), from.id(), to.id(), "1", "USD")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://tally.dev/problems/account-not-active"));
    }

    @Test
    void cannotSpendFromSomeoneElsesAccount() throws Exception {
        Account victim = fixtures.fundedAccount(Fixtures.uniqueOwner("victim"), "100", "USD");
        Account thief = fixtures.account(Fixtures.uniqueOwner("thief"), "USD");

        transfer(thief.owner(), Fixtures.key(), victim.id(), thief.id(), "100", "USD")
                .andExpect(status().isForbidden());
    }

    @Test
    void requiresIdempotencyKey() throws Exception {
        mvc.perform(post("/api/v1/transfers")
                        .with(user("x"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void depositsAreAdminOnlyWithdrawalsAreOwnerOnly() throws Exception {
        String alice = Fixtures.uniqueOwner("alice");
        Account account = fixtures.account(alice, "JPY");
        String funds = "{\"amount\":5000,\"reference\":\"payroll\"}";

        mvc.perform(post("/api/v1/accounts/{id}/deposits", account.id())
                        .with(user(alice)).header("Idempotency-Key", Fixtures.key())
                        .contentType(MediaType.APPLICATION_JSON).content(funds))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/accounts/{id}/deposits", account.id())
                        .with(admin()).header("Idempotency-Key", Fixtures.key())
                        .contentType(MediaType.APPLICATION_JSON).content(funds))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("DEPOSIT"))
                .andExpect(jsonPath("$.amount").value("5000"));
        mvc.perform(post("/api/v1/accounts/{id}/withdrawals", account.id())
                        .with(user(alice)).header("Idempotency-Key", Fixtures.key())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":1200}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("WITHDRAWAL"));
        mvc.perform(get("/api/v1/accounts/{id}", account.id()).with(user(alice)))
                .andExpect(jsonPath("$.balance").value("3800"));
    }

    @Test
    void transferVisibilityIsLimitedToParticipants() throws Exception {
        String alice = Fixtures.uniqueOwner("alice");
        Account from = fixtures.fundedAccount(alice, "10", "USD");
        String bob = Fixtures.uniqueOwner("bob");
        Account to = fixtures.account(bob, "USD");
        String body = transfer(alice, Fixtures.key(), from.id(), to.id(), "1", "USD")
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.id");

        mvc.perform(get("/api/v1/transfers/{id}", id).with(user(alice))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/transfers/{id}", id).with(user(bob))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/transfers/{id}", id).with(user("eve"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/transfers/{id}", UUID.randomUUID()).with(admin()))
                .andExpect(status().isNotFound());
    }
}
