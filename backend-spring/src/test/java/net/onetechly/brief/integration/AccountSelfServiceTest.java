package net.onetechly.brief.integration;

import com.fasterxml.jackson.databind.JsonNode;
import net.onetechly.brief.controller.AccountController;
import net.onetechly.brief.mail.Mail;
import net.onetechly.brief.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 2.9 end to end: a member changes the password, and a confirmed address, while signed in.
 * Runs on H2 by default and on PostgreSQL when BRIEF_TEST_DB_URL is set, like the other classes.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "brief.auth.mode=strict",
                "brief.invite-code=",
                "brief.board=open",
                "brief.owner-username=",
                "brief.mail.resend-api-key=",
                "brief.public-url=https://brief.example",
                "brief.push.vapid-public-key=",
                "brief.push.vapid-private-key=",
                "spring.datasource.url=${BRIEF_TEST_DB_URL:jdbc:h2:mem:brief-self;DB_CLOSE_DELAY=-1}",
                "spring.datasource.username=${BRIEF_TEST_DB_USER:sa}",
                "spring.datasource.password=${BRIEF_TEST_DB_PASSWORD:sa}"})
class AccountSelfServiceTest extends ApiTestBase {

    @Autowired
    private JwtService jwtService;

    @Autowired
    private net.onetechly.brief.repository.AccountRepository accountTable;

    @Autowired
    private net.onetechly.brief.repository.AccountTokenRepository tokenTable;

    private int status(String method, String path, String body, String token) throws Exception {
        return send(method, path, body, token).statusCode();
    }

    private static String passwordChange(String current, String next) {
        return "{\"current_password\":\"" + current + "\",\"new_password\":\"" + next + "\"}";
    }

    private static String emailChange(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    private JsonNode me(String token) throws Exception {
        HttpResponse<String> response = send("GET", "/me", null, token);
        assertEquals(200, response.statusCode());
        return mapper.readTree(response.body());
    }

    // ------------------------------------------------------------------ the password

    @Test
    void theServerSaysItCanDoThis() throws Exception {
        assertEquals("on", mapper.readTree(get("/health").body()).get("account_changes").asText());
    }

    @Test
    void aNewPasswordKeepsThisDeviceAndSignsOutEveryOther() throws Exception {
        String here = registerConfirmed("Gilberto", "secret12");
        String phone = loginToken("Gilberto", "secret12");
        mailbox().clear();

        HttpResponse<String> response = send("POST", "/password/change", passwordChange("secret12", "better-pass-3"), here);

        assertEquals(200, response.statusCode());
        String renewed = response.headers().firstValue(AccountController.TOKEN_HEADER).orElseThrow();
        assertEquals("Gilberto", me(renewed).get("username").asText(), "this device goes on with its new token");
        assertEquals(401, status("GET", "/me", null, phone), "the phone is signed out");
        assertEquals(401, status("GET", "/me", null, here), "and so is this device's old token");
        assertEquals(1, mapper.readTree(send("GET", "/sessions", null, renewed).body()).size(), "one session left: this one");

        assertEquals(401, status("POST", "/login", accountJson("Gilberto", "secret12"), null));
        assertEquals(200, status("POST", "/login", accountJson("Gilberto", "better-pass-3"), null));
        Mail notice = mailbox().lastTo("gilberto@example.test");
        assertNotNull(notice, "the confirmed address is told");
        assertTrue(notice.subject().contains("password was changed"));
    }

    @Test
    void theRefusalsOfAPasswordChange() throws Exception {
        String token = registerConfirmed("Gilberto", "secret12");

        assertEquals(401, status("POST", "/password/change", passwordChange("secret12", "better-pass-3"), null));
        assertEquals(403, status("POST", "/password/change", passwordChange("wrong-one-1", "better-pass-3"), token));
        assertEquals(400, status("POST", "/password/change", passwordChange("secret12", "short1"), token), "strict: 8 characters");
        assertEquals(400, status("POST", "/password/change", passwordChange("secret12", "gilberto"), token));
        assertEquals(400, status("POST", "/password/change", "{\"current_password\":\"secret12\"}", token), "no new password");
        assertEquals(200, status("GET", "/me", null, token), "nothing was changed by a refusal");
        assertEquals(409, status("POST", "/password/change", passwordChange("secret12", "better-pass-3"), jwtService.issue(2, 0)),
                "a token from before 2.8 names no session to keep: sign in again first");
    }

    @Test
    void wrongPasswordsAreCountedWithSignIns() throws Exception {
        String token = registerConfirmed("Gilberto", "secret12");
        for (int i = 0; i < 5; i++) {
            assertEquals(403, status("POST", "/password/change", passwordChange("guess-" + i + "aaa", "better-pass-3"), token));
        }
        assertEquals(429, status("POST", "/password/change", passwordChange("secret12", "better-pass-3"), token), "locked, even if right");
        assertEquals(429, status("POST", "/login", accountJson("Gilberto", "secret12"), null), "the same counter as signing in");
        assertEquals(429, status("POST", "/email/change", emailChange("g2@example.test", "secret12"), token));
    }

    @Test
    void aWeakNewPasswordAfterARightCurrentOneIsNotAWrongAttempt() throws Exception {
        String token = registerConfirmed("Gilberto", "secret12");
        for (int i = 0; i < 4; i++) {
            assertEquals(403, status("POST", "/password/change", passwordChange("guess-" + i + "aaa", "better-pass-3"), token));
        }
        assertEquals(400, status("POST", "/password/change", passwordChange("secret12", "weak"), token), "right password, weak new one");
        for (int i = 0; i < 4; i++) {
            assertEquals(403, status("POST", "/password/change", passwordChange("guess-" + i + "bbb", "better-pass-3"), token),
                    "the count started again");
        }
    }

    // ------------------------------------------------------------------ a confirmed address

    /** Asks for a change, approves it from the current address, and returns the link sent to the new one. */
    private String approvedChange(String token, String current, String next) throws Exception {
        assertEquals(200, status("POST", "/email/change", emailChange(next, "secret12"), token));
        assertEquals(200, status("POST", "/email/change/approve", tokenJson(secretMailedTo(current, "approve")), null));
        return secretMailedTo(next, "verify");
    }

    @Test
    void aNewAddressNeedsTheCurrentInboxThenTheNewOne() throws Exception {
        String token = registerConfirmed("Gilberto", "secret12");
        mailbox().clear();

        HttpResponse<String> asked = send("POST", "/email/change", emailChange("Gil.New@Example.test", "secret12"), token);

        assertEquals(200, asked.statusCode());
        JsonNode profile = mapper.readTree(asked.body());
        assertEquals("gilberto@example.test", profile.get("email").asText());
        assertTrue(profile.get("email_verified").asBoolean());
        assertEquals("gil.new@example.test", profile.get("pending_email").asText());
        assertEquals("approve", profile.get("pending_email_step").asText());
        assertFalse(profile.get("pending_email_bounced").asBoolean());
        assertTrue(profile.get("can_post").asBoolean());
        assertNull(mailbox().lastTo("gil.new@example.test"), "nothing goes to the new address before the approval");
        assertTrue(mailbox().lastTo("gilberto@example.test").subject().contains("Approve"));

        // Step 1: the current inbox approves; the new address gets its link.
        String approval = secretMailedTo("gilberto@example.test", "approve");
        assertEquals(400, status("POST", "/email/verify", tokenJson(approval), null), "opening the link alone approves nothing");
        HttpResponse<String> shown = send("POST", "/email/change/approval", tokenJson(approval), null);
        assertEquals(200, shown.statusCode());
        JsonNode page = mapper.readTree(shown.body());
        assertEquals("Gilberto", page.get("username").asText());
        assertEquals("gilberto@example.test", page.get("email").asText());
        assertEquals("gil.new@example.test", page.get("new_email").asText());
        assertNull(mailbox().lastTo("gil.new@example.test"), "looking approves nothing");
        assertEquals(200, status("POST", "/email/change/approve", tokenJson(approval), null));
        assertEquals(400, status("POST", "/email/change/approve", tokenJson(approval), null), "once");
        assertEquals("confirm", me(token).get("pending_email_step").asText());
        assertEquals("gilberto@example.test", me(token).get("email").asText(), "still the old one");

        // Until the change is finished, the old address is the account's: "Forgot password?" goes there.
        assertEquals(200, status("POST", "/password/forgot", emailJson("gil.new@example.test"), null));
        assertFalse(mailbox().lastTo("gil.new@example.test").text().contains("/?reset="), "no reset link to a pending address");

        // Step 2: the new inbox proves itself.
        HttpResponse<String> opened = send("POST", "/email/verify", tokenJson(secretMailedTo("gil.new@example.test", "verify")), null);
        assertEquals(200, opened.statusCode());
        assertTrue(mapper.readTree(opened.body()).get("email_changed").asBoolean());

        JsonNode now = me(token);
        assertEquals("gil.new@example.test", now.get("email").asText());
        assertTrue(now.get("email_verified").asBoolean());
        assertTrue(now.get("pending_email").isNull());
        assertEquals(200, status("GET", "/me", null, token), "changing the address signs nobody out");
        assertTrue(mailbox().lastTo("gilberto@example.test").subject().contains("was changed"), "the old address is told");

        mailbox().clear();
        assertEquals(200, status("POST", "/password/forgot", emailJson("gil.new@example.test"), null));
        assertNotNull(mailbox().lastTo("gil.new@example.test"), "now the reset link goes to the new address");
        assertEquals(200, status("POST", "/password/forgot", emailJson("gilberto@example.test"), null));
        assertNull(mailbox().lastTo("gilberto@example.test"), "and no longer to the old one");
    }

    @Test
    void aFirstAddressStillAnswersThatNothingChanged() throws Exception {
        assertEquals(200, send("POST", "/register", registrationJson("Mayayo", "secret12", "mayayo@example.test"), null).statusCode());
        HttpResponse<String> opened = send("POST", "/email/verify", tokenJson(secretMailedTo("mayayo@example.test", "verify")), null);
        assertEquals(200, opened.statusCode());
        assertFalse(mapper.readTree(opened.body()).get("email_changed").asBoolean());
    }

    @Test
    void theRefusalsOfAnAddressChange() throws Exception {
        String token = registerConfirmed("Gilberto", "secret12");
        registerConfirmed("Mayayo", "secret12");
        assertEquals(200, send("POST", "/register", registrationJson("Lovepets", "secret12", "love@example.test"), null).statusCode());
        String unconfirmed = loginToken("Lovepets", "secret12");

        assertEquals(401, status("POST", "/email/change", emailChange("g2@example.test", "secret12"), null));
        assertEquals(403, status("POST", "/email/change", emailChange("g2@example.test", "wrong-one-1"), token));
        assertEquals(400, status("POST", "/email/change", emailChange("not an address", "secret12"), token));
        assertEquals(400, status("POST", "/email/change", emailChange("GILBERTO@example.test", "secret12"), token), "the same one");
        assertEquals(400, status("POST", "/email/change", emailChange("mayayo@example.test", "secret12"), token), "Mayayo's");
        assertEquals(400, status("POST", "/email/change", emailChange("love2@example.test", "secret12"), unconfirmed),
                "not confirmed yet: corrected the 2.4 way");
        assertEquals(200, status("POST", "/accounts/4/email", emailJson("love2@example.test"), unconfirmed), "like this");

        assertEquals(200, status("POST", "/email/change", emailChange("g2@example.test", "secret12"), token));
        assertEquals(429, status("POST", "/email/change", emailChange("g3@example.test", "secret12"), token), "one a minute");
        assertEquals(400, status("POST", "/accounts/2/email", emailJson("g3@example.test"), token),
                "the 2.4 way stays closed to a confirmed address");
    }

    @Test
    void aCancelledChangeLeavesItsLinksWithNothingToDo() throws Exception {
        String token = registerConfirmed("Gilberto", "secret12");
        String confirm = approvedChange(token, "gilberto@example.test", "g2@example.test");

        HttpResponse<String> cancelled = send("POST", "/email/change/cancel", null, token);
        assertEquals(200, cancelled.statusCode());
        assertTrue(mapper.readTree(cancelled.body()).get("pending_email").isNull());
        assertEquals(401, status("POST", "/email/change/cancel", null, null));
        assertEquals(0, (int) jdbc.queryForObject("select count(*) from account_token where address is not null", Integer.class),
                "the address leaves the links too");

        assertEquals(400, status("POST", "/email/verify", tokenJson(confirm), null));
        assertEquals("gilberto@example.test", me(token).get("email").asText());
    }

    @Test
    void twoAccountsAskingForOneAddressTheFirstToConfirmGetsIt() throws Exception {
        String gilberto = registerConfirmed("Gilberto", "secret12");
        String mayayo = registerConfirmed("Mayayo", "secret12");
        String gilbertosLink = approvedChange(gilberto, "gilberto@example.test", "shared@example.test");
        String mayayosLink = approvedChange(mayayo, "mayayo@example.test", "shared@example.test");

        assertEquals(200, status("POST", "/email/verify", tokenJson(mayayosLink), null));
        assertEquals(400, status("POST", "/email/verify", tokenJson(gilbertosLink), null), "taken in the meantime");
        assertEquals("gilberto@example.test", me(gilberto).get("email").asText());
        assertEquals("shared@example.test", me(mayayo).get("email").asText());
    }

    @Test
    void expiredPendingAddressesAndLinkAddressesAreForgotten() throws Exception {
        // The two purge statements, run against the real database (H2, or PostgreSQL).
        String token = registerConfirmed("Gilberto", "secret12");
        assertEquals(200, status("POST", "/email/change", emailChange("g2@example.test", "secret12"), token));
        long later = System.currentTimeMillis() / 1000 + 25 * 60 * 60;

        assertEquals(0, accountTable.clearExpiredPendingEmails(later - 2 * 60 * 60), "not expired yet");
        assertEquals(1, accountTable.clearExpiredPendingEmails(later));
        assertEquals(1, tokenTable.forgetExpiredAddresses(later));
        assertEquals(0, (int) jdbc.queryForObject("select count(*) from account where pending_email is not null", Integer.class));
        assertEquals(0, (int) jdbc.queryForObject("select count(*) from account_token where address is not null", Integer.class));
        assertEquals("gilberto@example.test", me(token).get("email").asText(), "the confirmed address is untouched");
    }

    @Test
    void aPasswordAloneCannotMoveTheAccount() throws Exception {
        // Review of 2.9.0: someone who learned the password changed the address to their own inbox
        // and opened the link there. Now the current inbox must approve first.
        String token = registerConfirmed("Gilberto", "secret12");
        String thief = loginToken("Gilberto", "secret12");
        assertEquals(200, status("POST", "/email/change", emailChange("thief@example.test", "secret12"), thief));
        assertNull(mailbox().lastTo("thief@example.test"), "the thief's inbox receives nothing to open");
        String approval = secretMailedTo("gilberto@example.test", "approve");

        // Gilberto reads the approval mail, does not open it, and changes his password instead.
        HttpResponse<String> changed = send("POST", "/password/change", passwordChange("secret12", "taken-back-9"), token);
        assertEquals(200, changed.statusCode());
        assertEquals(400, status("POST", "/email/change/approve", tokenJson(approval), null),
                "even the approval link no longer does anything");
        assertEquals(401, status("GET", "/me", null, thief), "and the thief is signed out");
        String renewed = changed.headers().firstValue(AccountController.TOKEN_HEADER).orElseThrow();
        assertTrue(me(renewed).get("pending_email").isNull());
        assertEquals("gilberto@example.test", me(renewed).get("email").asText());
    }

    @Test
    void thisWasntMeStopsTheChange() throws Exception {
        String token = registerConfirmed("Gilberto", "secret12");
        assertEquals(200, status("POST", "/email/change", emailChange("thief@example.test", "secret12"), token));
        String approval = secretMailedTo("gilberto@example.test", "approve");

        assertEquals(200, status("POST", "/email/change/deny", tokenJson(approval), null));

        assertTrue(me(token).get("pending_email").isNull());
        assertEquals(400, status("POST", "/email/change/approve", tokenJson(approval), null));
        assertNull(mailbox().lastTo("thief@example.test"));
        assertEquals(400, status("POST", "/email/change/approval", tokenJson("no-such-link-at-all-000"), null));
    }

    @Test
    void aFinishedChangeRetiresAPasswordLinkMailedToTheOldInbox() throws Exception {
        String token = registerConfirmed("Gilberto", "secret12");
        assertEquals(200, status("POST", "/password/forgot", emailJson("gilberto@example.test"), null));
        String reset = secretMailedTo("gilberto@example.test", "reset");
        String confirm = approvedChange(token, "gilberto@example.test", "g2@example.test");
        assertEquals(200, status("POST", "/email/verify", tokenJson(confirm), null));

        assertEquals(400, status("POST", "/password/reset", "{\"token\":\"" + reset + "\",\"password\":\"stolen-pass-9\"}", null));
        assertEquals(200, status("GET", "/me", null, token), "and the member is still signed in");
    }

    @Test
    void deletingTheAccountForgetsABounceReportAboutItsPendingAddress() throws Exception {
        String token = registerConfirmed("Gilberto", "secret12");
        assertEquals(200, status("POST", "/email/change", emailChange("g2@example.test", "secret12"), token));
        jdbc.update("insert into email_bounce (address, kind, reason, bounced_at) values (?, ?, ?, ?)",
                "g2@example.test", "bounced", "no such mailbox", System.currentTimeMillis() / 1000);

        assertEquals(200, status("POST", "/accounts/2/deletion", "{\"password\":\"secret12\"}", token));

        assertEquals(0, (int) jdbc.queryForObject("select count(*) from email_bounce", Integer.class), "Privacy notice");
    }

    @Test
    void aResetOfThePasswordStopsAChangeUnderWay() throws Exception {
        String token = registerConfirmed("Gilberto", "secret12");
        String confirm = approvedChange(token, "gilberto@example.test", "g2@example.test");

        assertEquals(200, status("POST", "/password/forgot", emailJson("gilberto@example.test"), null));
        String reset = secretMailedTo("gilberto@example.test", "reset");
        assertEquals(200, status("POST", "/password/reset", "{\"token\":\"" + reset + "\",\"password\":\"taken-back-9\"}", null));

        assertEquals(400, status("POST", "/email/verify", tokenJson(confirm), null));
        JsonNode profile = me(loginToken("Gilberto", "taken-back-9"));
        assertEquals("gilberto@example.test", profile.get("email").asText());
        assertTrue(profile.get("pending_email").isNull());
    }
}
