package net.onetechly.brief.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Starting a board at sign-up (3.2.0): with BRIEF_SIGNUP=open, a newcomer without an invitation
 * creates an account together with a board of their own, on a closed site.
 *
 * Set up as briefmessage.net will be: strict mode, closed board, testuser1 the operator, sign-up open.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "brief.auth.mode=strict",
                "brief.board=closed",
                "brief.signup=open",
                "brief.owner-username=TestUser1",
                "brief.invite-code=",
                "brief.mail.resend-api-key=",
                "brief.push.vapid-public-key=",
                "brief.push.vapid-private-key=",
                "spring.datasource.url=${BRIEF_TEST_DB_URL:jdbc:h2:mem:brief-start-board;DB_CLOSE_DELAY=-1}",
                "spring.datasource.username=${BRIEF_TEST_DB_USER:sa}",
                "spring.datasource.password=${BRIEF_TEST_DB_PASSWORD:sa}"})
class StartABoardTest extends ApiTestBase {

    @BeforeEach
    void freshCounts() {
        loginRateLimiter.reset();
    }

    private HttpResponse<String> start(String username, String board) throws Exception {
        return send("POST", "/register", startBoardJson(username, "secret12", username + "@example.test", board), null);
    }

    @Test
    void healthSaysSignupIsOpen() throws Exception {
        assertEquals("open", mapper.readTree(get("/health").body()).get("signup").asText());
    }

    @Test
    void aNewcomerStartsABoardRunsItAndIsOnNoOther() throws Exception {
        HttpResponse<String> created = start("Xiggyorn", "Family Chat");
        assertEquals(200, created.statusCode(), created.body());
        String token = loginToken("Xiggyorn", "secret12");

        JsonNode boards = mapper.readTree(send("GET", "/boards", null, token).body());
        assertEquals(1, boards.size(), "only the board they started");
        assertEquals("Family Chat", boards.get(0).get("name").asText());
        assertTrue(boards.get(0).get("is_owner").asBoolean());
        assertNotEquals(1, boards.get(0).get("board_id").asInt());

        // Reading works on their own board without a header (it is their only board) ...
        assertEquals(200, send("GET", "/messages", null, token).statusCode());
        // ... and board 1 stays closed to them.
        assertEquals(403, send("GET", "/messages", null, token, onBoard(1)).statusCode());
    }

    @Test
    void postingAndInvitingWaitForTheConfirmedAddress() throws Exception {
        assertEquals(200, start("Xiggyorn", "Family Chat").statusCode());
        String token = loginToken("Xiggyorn", "secret12");
        int me = mapper.readTree(send("GET", "/me", null, token).body()).get("account_id").asInt();

        assertEquals(403, send("POST", "/messages", messageJson(me, "hello", 1796900000L), token).statusCode());
        assertNotEquals(200, send("POST", "/invitations", emailJson("friend@example.test"), token).statusCode());
        assertEquals(403, send("POST", "/invitations/link", null, token).statusCode());

        confirmEmail("xiggyorn@example.test");
        assertEquals(200, send("POST", "/messages", messageJson(me, "hello", 1796900000L), token).statusCode());
        assertEquals(200, send("POST", "/invitations", emailJson("friend@example.test"), token).statusCode());
    }

    @Test
    void withoutABoardNameANewcomerStillNeedsAnInvitation() throws Exception {
        assertEquals(403, send("POST", "/register", registrationJson("Nobody", "secret12", "nobody@example.test"), null).statusCode());
        assertEquals(0, jdbc.queryForObject("select count(*) from account where username = 'Nobody'", Integer.class));
    }

    @Test
    void aBadBoardNameStoresNothing() throws Exception {
        assertEquals(403, start("Xiggyorn", "   ").statusCode(), "blank is no name: no board, so an invitation is asked for");
        assertEquals(400, start("Xiggyorn", "\u202Eevil").statusCode());
        assertEquals(400, start("Xiggyorn", "x".repeat(61)).statusCode());
        assertEquals(0, jdbc.queryForObject("select count(*) from account where username = 'Xiggyorn'", Integer.class));
        assertEquals(1, jdbc.queryForObject("select count(*) from board", Integer.class));
    }

    @Test
    void theOperatorsNameAndTakenNamesAreRefusedAsBefore() throws Exception {
        assertEquals(400, start("testuser1", "Mine").statusCode());
        assertEquals(400, start("TESTUSER1", "Mine").statusCode());
        assertEquals(1, jdbc.queryForObject("select count(*) from board", Integer.class));
    }

    @Test
    void fiveBoardsFromOneAddressThenAWait() throws Exception {
        for (int i = 1; i <= 5; i++) {
            assertEquals(200, start("Starter" + i, "Board " + i).statusCode());
        }
        assertEquals(429, start("Starter6", "Board 6").statusCode());
    }

    @Test
    void atMostSixtyNewBoardsAnHourFromEveryone() throws Exception {
        for (int i = 0; i < 60; i++) {
            jdbc.update("insert into board (name, created_at) values (?, ?)", "Busy " + i, System.currentTimeMillis() / 1000);
        }
        assertEquals(429, start("Latecomer", "One more").statusCode());
        assertEquals(0, jdbc.queryForObject("select count(*) from account where username = 'Latecomer'", Integer.class));
    }

    @Test
    void anInvitationAndANewBoardTogetherAreRefused() throws Exception {
        String owner = loginToken("testuser1", "password");
        assertEquals(200, send("POST", "/invitations", emailJson("guest@example.test"), owner).statusCode());
        String secret = secretMailedTo("guest@example.test", "invite");
        String body = "{\"username\":\"Guest\",\"password\":\"secret12\",\"email\":\"guest@example.test\","
                + "\"invitation\":\"" + secret + "\",\"board\":\"Mine\"}";
        assertEquals(400, send("POST", "/register", body, null).statusCode());
        // the invitation still works on its own
        assertEquals(200, send("POST", "/register", registrationJson("Guest", "secret12", null, secret), null).statusCode());
    }
}
