package net.onetechly.brief.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The operator page (3.2.0): counts for the whole service, and suspending a board.
 *
 * testuser1 is the operator (BRIEF_OWNER_USERNAME) and runs board 1. Before each test zoe starts
 * "Zoe's team" (board 2) through open sign-up, confirms her address and writes one post there.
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
                "spring.datasource.url=${BRIEF_TEST_DB_URL:jdbc:h2:mem:brief-operator;DB_CLOSE_DELAY=-1}",
                "spring.datasource.username=${BRIEF_TEST_DB_USER:sa}",
                "spring.datasource.password=${BRIEF_TEST_DB_PASSWORD:sa}"})
class OperatorTest extends ApiTestBase {

    private static final String SECRET_POST = "the plan nobody else may read";

    private String operator;
    private String zoe;
    private int team;

    @BeforeEach
    void zoeStartsATeam() throws Exception {
        loginRateLimiter.reset();
        operator = loginToken("testuser1", "password");
        assertEquals(200, send("POST", "/register",
                startBoardJson("zoe", "secret12", "zoe@example.test", "Zoe's team"), null).statusCode());
        confirmEmail("zoe@example.test");
        zoe = loginToken("zoe", "secret12");
        JsonNode me = mapper.readTree(send("GET", "/me", null, zoe).body());
        team = mapper.readTree(send("GET", "/boards", null, zoe).body()).get(0).get("board_id").asInt();
        assertEquals(200, send("POST", "/messages", messageJson(me.get("account_id").asInt(), SECRET_POST, 1796900000L),
                zoe).statusCode());
    }

    @Test
    void onlyTheOperatorSeesThePage() throws Exception {
        assertTrue(mapper.readTree(send("GET", "/me", null, operator).body()).get("is_operator").asBoolean());
        assertFalse(mapper.readTree(send("GET", "/me", null, zoe).body()).get("is_operator").asBoolean());

        assertEquals(401, send("GET", "/operator/summary", null, null).statusCode());
        assertEquals(403, send("GET", "/operator/summary", null, zoe).statusCode());
        assertEquals(403, send("POST", "/operator/boards/1/suspend", null, zoe).statusCode());
        assertEquals(403, send("POST", "/operator/boards/" + team + "/lift", null, zoe).statusCode());
    }

    @Test
    void thePageCountsButNeverShowsWhatAnyoneWrote() throws Exception {
        HttpResponse<String> response = send("GET", "/operator/summary", null, operator);
        assertEquals(200, response.statusCode());
        JsonNode summary = mapper.readTree(response.body());
        assertEquals(2, summary.get("accounts").asInt());
        assertEquals(2, summary.get("boards").asInt());
        assertEquals(0, summary.get("suspended_boards").asInt());
        JsonNode newest = summary.get("boards_list").get(0);
        assertEquals(team, newest.get("board_id").asInt(), "newest board first");
        assertEquals("Zoe's team", newest.get("name").asText());
        assertEquals("zoe", newest.get("owner").asText());
        assertEquals(1, newest.get("members").asInt());
        assertEquals(1, newest.get("posts").asInt());
        assertTrue(newest.get("suspended_at").isNull());
        assertEquals("testuser1", summary.get("boards_list").get(1).get("owner").asText());

        assertFalse(response.body().contains(SECRET_POST), "no post text");
        assertFalse(response.body().contains("zoe@example.test"), "no addresses");
        // and the operator, who is not on zoe's board, still cannot read it
        assertEquals(403, send("GET", "/messages", null, operator, onBoard(team)).statusCode());
    }

    @Test
    void aSuspendedBoardAnswersNothingUntilItIsLifted() throws Exception {
        HttpResponse<String> suspended = send("POST", "/operator/boards/" + team + "/suspend", null, operator);
        assertEquals(200, suspended.statusCode());
        assertFalse(mapper.readTree(suspended.body()).get("suspended_at").isNull());

        assertEquals(403, send("GET", "/messages", null, zoe).statusCode(), "her only board: no header needed");
        assertEquals(403, send("GET", "/messages", null, zoe, onBoard(team)).statusCode());
        assertEquals(403, send("POST", "/invitations/link", null, zoe, onBoard(team)).statusCode());
        JsonNode boards = mapper.readTree(send("GET", "/boards", null, zoe).body());
        assertTrue(boards.get(0).get("suspended").asBoolean(), "the web app learns why");
        assertEquals(1, mapper.readTree(send("GET", "/operator/summary", null, operator).body())
                .get("suspended_boards").asInt());

        assertEquals(200, send("POST", "/operator/boards/" + team + "/lift", null, operator).statusCode());
        assertEquals(200, send("GET", "/messages", null, zoe).statusCode());
        assertFalse(mapper.readTree(send("GET", "/boards", null, zoe).body()).get(0).get("suspended").asBoolean());
    }

    @Test
    void invitationsToASuspendedBoardStopWorking() throws Exception {
        HttpResponse<String> link = send("POST", "/invitations/link", null, zoe);
        assertEquals(200, link.statusCode());
        String url = mapper.readTree(link.body()).get("link").asText();
        String secret = url.substring(url.indexOf("/?invite=") + "/?invite=".length());

        assertEquals(200, send("POST", "/operator/boards/" + team + "/suspend", null, operator).statusCode());
        assertEquals(403, send("POST", "/register", registrationJson("guest", "secret12", "guest@example.test", secret), null)
                .statusCode());

        assertEquals(200, send("POST", "/operator/boards/" + team + "/lift", null, operator).statusCode());
        assertEquals(200, send("POST", "/register", registrationJson("guest", "secret12", "guest@example.test", secret), null)
                .statusCode());
    }

    @Test
    void theOperatorCannotSuspendTheirOwnBoardOrOneThatDoesNotExist() throws Exception {
        assertEquals(400, send("POST", "/operator/boards/1/suspend", null, operator).statusCode());
        assertEquals(404, send("POST", "/operator/boards/9999/suspend", null, operator).statusCode());
        assertEquals(404, send("POST", "/operator/boards/9999/lift", null, operator).statusCode());
    }

    @Test
    void boardOneCannotBeSuspended() throws Exception {
        // even when the operator does not run it: here zoe does
        jdbc.update("update board set owner_id = (select account_id from account where username = 'zoe') where board_id = 1");
        assertEquals(400, send("POST", "/operator/boards/1/suspend", null, operator).statusCode());
    }

    @Test
    void theOperatorCannotSuspendABoardTheyStarted() throws Exception {
        HttpResponse<String> created = send("POST", "/boards", "{\"name\":\"Ops\"}", operator);
        assertEquals(200, created.statusCode(), created.body());
        int ops = mapper.readTree(created.body()).get("board_id").asInt();
        assertEquals(400, send("POST", "/operator/boards/" + ops + "/suspend", null, operator).statusCode());
    }

    @Test
    void aSuspendedBoardCannotBeLeft() throws Exception {
        // zoe joins board 1 too, so the team is not her only board
        jdbc.update("insert into board_member (board_id, account_id, joined_at) select 1, account_id, 1 from account where username = 'zoe'");
        assertEquals(200, send("POST", "/operator/boards/" + team + "/suspend", null, operator).statusCode());
        assertEquals(403, send("POST", "/boards/" + team + "/leave", null, zoe).statusCode(), "nothing on it changes");
        assertEquals(1, jdbc.queryForObject("select count(*) from message where board_id = ?", Integer.class, team));
    }

    @Test
    void suspendingTwiceKeepsTheFirstTime() throws Exception {
        long first = mapper.readTree(send("POST", "/operator/boards/" + team + "/suspend", null, operator).body())
                .get("suspended_at").asLong();
        long second = mapper.readTree(send("POST", "/operator/boards/" + team + "/suspend", null, operator).body())
                .get("suspended_at").asLong();
        assertEquals(first, second);
    }
}
