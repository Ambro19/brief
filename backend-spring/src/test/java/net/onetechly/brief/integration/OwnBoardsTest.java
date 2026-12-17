package net.onetechly.brief.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Boards of their own (3.1.0): a member creates a board, invites people onto it, and members
 * switch between their boards with the header X-Brief-Board. Everything through the API.
 *
 * Set up as on briefmessage.net: strict mode, a closed board, testuser1 runs board 1 (the setting
 * BRIEF_OWNER_USERNAME). Before each test the owner invites alice and bob onto board 1; then alice
 * creates "Book club" through POST /boards, which becomes board 2, run by her.
 *
 *   board 1 (run by testuser1):  testuser1 (1), alice (2), bob (3)
 *   board 2 "Book club" (alice): alice
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "brief.auth.mode=strict",
                "brief.board=closed",
                "brief.owner-username=TestUser1",
                "brief.invite-code=",
                "brief.mail.resend-api-key=",     // never real mail from a test, whatever the machine has set
                "brief.push.vapid-public-key=",   // notifications off, whatever the machine has set
                "brief.push.vapid-private-key=",
                "spring.datasource.url=${BRIEF_TEST_DB_URL:jdbc:h2:mem:brief-own-boards;DB_CLOSE_DELAY=-1}",
                "spring.datasource.username=${BRIEF_TEST_DB_USER:sa}",
                "spring.datasource.password=${BRIEF_TEST_DB_PASSWORD:sa}"})
class OwnBoardsTest extends ApiTestBase {

    private static final int OWNER = 1;
    private static final int ALICE = 2;
    private static final int BOB = 3;
    private static final int CLUB = 2;   // the board alice creates

    private String owner;   // login tokens
    private String alice;
    private String bob;

    /** The owner of board 1 invites this person by mail; they join with the link. Returns their login token. */
    private String invitedMember(String username) throws Exception {
        String email = username + "@example.test";
        assertEquals(200, send("POST", "/invitations", emailJson(email), owner).statusCode());
        String secret = secretMailedTo(email, "invite");
        assertEquals(200, send("POST", "/register", registrationJson(username, "secret12", null, secret), null).statusCode());
        return loginToken(username, "secret12");
    }

    @BeforeEach
    void aClubOfAlices() throws Exception {
        owner = loginToken("testuser1", "password");
        alice = invitedMember("alice");
        bob = invitedMember("bob");
        HttpResponse<String> created = send("POST", "/boards", "{\"name\":\"  Book    club \"}", alice);
        assertEquals(200, created.statusCode(), created.body());
        JsonNode club = mapper.readTree(created.body());
        assertEquals(CLUB, club.get("board_id").asInt());
    }

    private static String nameJson(String name) {
        return "{\"name\":\"" + name + "\"}";
    }

    private int post(String token, int author, String text, Map<String, String> board) throws Exception {
        HttpResponse<String> response = send("POST", "/messages", messageJson(author, text, 1796900000L), token, board);
        assertEquals(200, response.statusCode(), text);
        return mapper.readTree(response.body()).get("message_id").asInt();
    }

    private List<Integer> ids(HttpResponse<String> response, String field) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        List<Integer> ids = new ArrayList<>();
        for (JsonNode node : mapper.readTree(response.body())) {
            ids.add(node.get(field).asInt());
        }
        return ids;
    }

    /** The secret of an invitation link made by this owner for this board. */
    private String linkSecret(String token, int boardId) throws Exception {
        HttpResponse<String> response = send("POST", "/invitations/link", null, token, onBoard(boardId));
        assertEquals(200, response.statusCode());
        String link = mapper.readTree(response.body()).get("link").asText();
        return link.substring(link.indexOf("/?invite=") + "/?invite=".length());
    }

    // ---- creating a board ----

    @Test
    void theCreatorRunsTheNewBoardAndIsItsOnlyMember() throws Exception {
        JsonNode boards = mapper.readTree(send("GET", "/boards", null, alice).body());

        assertEquals(2, boards.size());
        assertEquals(1, boards.get(0).get("board_id").asInt());
        assertFalse(boards.get(0).get("is_owner").asBoolean());
        assertEquals(3, boards.get(0).get("members").asInt());
        assertEquals("Book club", boards.get(1).get("name").asText(), "trimmed, inner spaces made one");
        assertTrue(boards.get(1).get("is_owner").asBoolean());
        assertEquals(1, boards.get(1).get("members").asInt());

        assertEquals(List.of(ALICE), ids(send("GET", "/accounts", null, alice, onBoard(CLUB)), "account_id"));
        assertEquals(1, mapper.readTree(send("GET", "/boards", null, bob).body()).size(), "bob is not on the club");
    }

    @Test
    void isOwnerInTheProfileIsAboutTheBoardOfTheRequest() throws Exception {
        assertTrue(mapper.readTree(send("GET", "/me", null, alice, onBoard(CLUB)).body()).get("is_owner").asBoolean());
        assertFalse(mapper.readTree(send("GET", "/me", null, alice).body()).get("is_owner").asBoolean(), "board 1 by default");
        assertTrue(mapper.readTree(send("GET", "/me", null, owner).body()).get("is_owner").asBoolean());
        // a board the caller is not on: the profile still comes, as "not the owner"
        assertFalse(mapper.readTree(send("GET", "/me", null, bob, onBoard(CLUB)).body()).get("is_owner").asBoolean());
    }

    @Test
    void aBoardNeedsASensibleNameAndASignedInMemberWhoMayPost() throws Exception {
        assertEquals(400, send("POST", "/boards", nameJson("   "), alice).statusCode());
        assertEquals(400, send("POST", "/boards", nameJson("x".repeat(61)), alice).statusCode());
        assertEquals(200, send("POST", "/boards", nameJson("x".repeat(60)), alice).statusCode());
        assertEquals(400, send("POST", "/boards", nameJson("a \\u0007 bell"), alice).statusCode(), "control characters");
        assertEquals(400, send("POST", "/boards", nameJson("refund \\u202egnp.exe"), alice).statusCode(), "text turned backwards");
        assertEquals(200, send("POST", "/boards", nameJson("Family \\ud83d\\udc68\\u200d\\ud83d\\udc67"), alice).statusCode(),
                "the joiner inside an emoji is fine");
        assertEquals("two lines", mapper.readTree(send("POST", "/boards", nameJson("two\\nlines"), alice).body()).get("name").asText(),
                "a line break is a space");
        assertEquals(400, send("POST", "/boards", "{}", alice).statusCode());
        assertEquals(401, send("POST", "/boards", nameJson("Anonymous"), null).statusCode());
        assertEquals(401, send("GET", "/boards", null, null).statusCode());

        jdbc.update("update account set email_verified_at = null where account_id = ?", BOB);
        assertEquals(403, send("POST", "/boards", nameJson("Unconfirmed"), bob).statusCode());
    }

    @Test
    void aMemberRunsAtMostTenBoards() throws Exception {
        for (int i = 2; i <= 10; i++) {   // the club is the first
            assertEquals(200, send("POST", "/boards", nameJson("Board " + i), alice).statusCode());
        }
        assertEquals(400, send("POST", "/boards", nameJson("Board 11"), alice).statusCode());
        assertEquals(200, send("POST", "/boards", nameJson("Bob's first"), bob).statusCode(), "the limit is per member");
    }

    // ---- choosing a board ----

    @Test
    void theHeaderChoosesTheBoardOfEveryRequest() throws Exception {
        int onClub = post(alice, ALICE, "only for the club", onBoard(CLUB));
        int onOne = post(alice, ALICE, "for everyone", Map.of());

        assertEquals(List.of(onClub), ids(send("GET", "/messages", null, alice, onBoard(CLUB)), "message_id"));
        assertEquals(List.of(1, onOne), ids(send("GET", "/messages", null, alice), "message_id"));
        assertEquals(List.of(onClub), ids(send("GET", "/messages?limit=5", null, alice, onBoard(CLUB)), "message_id"));
        assertEquals("", send("GET", "/messages/" + onClub, null, alice).body(), "not on board 1");
        assertEquals(200, send("PATCH", "/messages/" + onClub, textJson("edited"), alice, onBoard(CLUB)).statusCode());
    }

    @Test
    void aBoardTheCallerIsNotOnIsRefused() throws Exception {
        post(alice, ALICE, "club only", onBoard(CLUB));

        assertEquals(403, send("GET", "/messages", null, bob, onBoard(CLUB)).statusCode());
        assertEquals(403, send("POST", "/messages", messageJson(BOB, "sneaking in", 1L), bob, onBoard(CLUB)).statusCode());
        assertEquals(403, send("GET", "/accounts", null, bob, onBoard(CLUB)).statusCode());
        assertEquals(403, send("GET", "/messages", null, bob, onBoard(424242)).statusCode());
        assertEquals(400, send("GET", "/messages", null, bob, Map.of("X-Brief-Board", "club")).statusCode());
    }

    // ---- inviting onto one's board ----

    @Test
    void someoneNewJoinsTheBoardOfTheirInvitation() throws Exception {
        assertEquals(200, send("POST", "/invitations", emailJson("carol@example.test"), alice, onBoard(CLUB)).statusCode());
        String secret = secretMailedTo("carol@example.test", "invite");
        JsonNode info = mapper.readTree(send("POST", "/invitations/lookup", tokenJson(secret), null).body());
        assertEquals("alice", info.get("inviter").asText());
        assertEquals("Book club", info.get("board").asText());
        assertFalse(info.get("has_account").asBoolean());

        assertEquals(200, send("POST", "/register", registrationJson("carol", "secret12", null, secret), null).statusCode());

        assertEquals(CLUB, boardOf(4));
        String carol = loginToken("carol", "secret12");
        int hers = post(carol, 4, "hi club", Map.of());   // no header: her first board, the club
        assertEquals(List.of(hers), ids(send("GET", "/messages", null, alice, onBoard(CLUB)), "message_id"));
        assertEquals(403, send("GET", "/messages", null, carol, onBoard(1)).statusCode(), "she is not on board 1");
        assertEquals(1, ids(send("GET", "/invitations", null, alice, onBoard(CLUB)), "invitation_id").size());
    }

    @Test
    void aMemberOfAnotherBoardSignsInAndAccepts() throws Exception {
        assertEquals(200, send("POST", "/invitations", emailJson("bob@example.test"), alice, onBoard(CLUB)).statusCode());
        assertTrue(mailbox().lastTo("bob@example.test").text().contains("You already have an account"));
        String secret = secretMailedTo("bob@example.test", "invite");
        assertTrue(mapper.readTree(send("POST", "/invitations/lookup", tokenJson(secret), null).body()).get("has_account").asBoolean());
        assertEquals(400, send("POST", "/register", registrationJson("bob2", "secret12", null, secret), null).statusCode(),
                "one address, one account");

        HttpResponse<String> joined = send("POST", "/invitations/accept", tokenJson(secret), bob);

        assertEquals(200, joined.statusCode());
        assertEquals("Book club", mapper.readTree(joined.body()).get("name").asText());
        assertEquals(List.of(1, CLUB), ids(send("GET", "/boards", null, bob), "board_id"));
        int bobs = post(bob, BOB, "glad to be here", onBoard(CLUB));
        assertEquals(List.of(bobs), ids(send("GET", "/messages", null, alice, onBoard(CLUB)), "message_id"));
        assertEquals(400, send("POST", "/invitations/accept", tokenJson(secret), bob).statusCode(), "it works once");
    }

    @Test
    void aMailedInvitationIsAcceptedOnlyFromItsInbox() throws Exception {
        assertEquals(200, send("POST", "/invitations", emailJson("dan@example.test"), alice, onBoard(CLUB)).statusCode());
        String dans = secretMailedTo("dan@example.test", "invite");

        assertEquals(403, send("POST", "/invitations/accept", tokenJson(dans), bob).statusCode());
        assertEquals(401, send("POST", "/invitations/accept", tokenJson(dans), null).statusCode());
        assertEquals(List.of(1), ids(send("GET", "/boards", null, bob), "board_id"));
    }

    @Test
    void aLinkToPassOnWorksForAnyMemberWhoHoldsIt() throws Exception {
        String secret = linkSecret(alice, CLUB);

        assertEquals(200, send("POST", "/invitations/accept", tokenJson(secret), owner).statusCode());

        assertEquals(List.of(OWNER, ALICE), ids(send("GET", "/accounts", null, alice, onBoard(CLUB)), "account_id"));
    }

    @Test
    void onlyTheMemberWhoRunsABoardInvitesOntoIt() throws Exception {
        String secret = linkSecret(alice, CLUB);
        assertEquals(200, send("POST", "/invitations/accept", tokenJson(secret), bob).statusCode());   // bob is on the club now

        assertEquals(403, send("POST", "/invitations", emailJson("eve@example.test"), bob, onBoard(CLUB)).statusCode());
        assertEquals(200, send("POST", "/invitations/link", null, owner, onBoard(1)).statusCode(), "the owner of board 1 still runs it");
        assertEquals(403, send("GET", "/invitations", null, bob, onBoard(CLUB)).statusCode());
        assertEquals(403, send("POST", "/invitations", emailJson("eve@example.test"), alice).statusCode(), "alice does not run board 1");
    }

    @Test
    void anAlreadyMemberIsRefusedButOnlyOnTheirOwnBoard() throws Exception {
        assertEquals(400, send("POST", "/invitations", emailJson("alice@example.test"), alice, onBoard(CLUB)).statusCode());
        assertEquals(400, send("POST", "/invitations", emailJson("bob@example.test"), owner).statusCode(), "bob is on board 1");
    }

    // ---- leaving for good ----

    @Test
    void anOwnerWhoDeletesTheirAccountHandsTheBoardToWhoJoinedFirst() throws Exception {
        assertEquals(200, send("POST", "/invitations/accept", tokenJson(linkSecret(alice, CLUB)), bob).statusCode());
        assertEquals(200, send("POST", "/invitations/accept", tokenJson(linkSecret(alice, CLUB)), owner).statusCode());
        int bobs = post(bob, BOB, "still here", onBoard(CLUB));

        assertEquals(200, send("POST", "/accounts/" + ALICE + "/deletion", "{\"password\":\"secret12\"}", alice).statusCode());

        assertEquals(BOB, jdbc.queryForObject("select owner_id from board where board_id = ?", Integer.class, CLUB), "bob joined first");
        assertTrue(mapper.readTree(send("GET", "/me", null, bob, onBoard(CLUB)).body()).get("is_owner").asBoolean());
        assertEquals(List.of(bobs), ids(send("GET", "/messages", null, bob, onBoard(CLUB)), "message_id"));
        assertEquals(200, send("POST", "/invitations", emailJson("eve@example.test"), bob, onBoard(CLUB)).statusCode(), "bob runs it now");
    }

    @Test
    void theOwnerOfBoardOneStillCannotDeleteTheirAccount() throws Exception {
        assertEquals(400, send("POST", "/accounts/" + OWNER + "/deletion", "{\"password\":\"password\"}", owner).statusCode());
    }

    // ---- leaving a board ----

    @Test
    void aMemberLeavesABoardAndTheirPostsOnItGo() throws Exception {
        assertEquals(200, send("POST", "/invitations/accept", tokenJson(linkSecret(alice, CLUB)), bob).statusCode());
        post(bob, BOB, "passing through", onBoard(CLUB));
        int onOne = post(bob, BOB, "on board one", Map.of());

        HttpResponse<String> left = send("POST", "/boards/" + CLUB + "/leave", null, bob);

        assertEquals(200, left.statusCode());
        assertEquals(List.of(1), ids(left, "board_id"));
        assertEquals(0, jdbc.queryForObject("select count(*) from message where board_id = ? and posted_by = ?", Integer.class, CLUB, BOB));
        assertTrue(ids(send("GET", "/messages", null, bob), "message_id").contains(onOne), "his posts elsewhere stay");
        assertEquals(403, send("GET", "/messages", null, bob, onBoard(CLUB)).statusCode());
    }

    @Test
    void anOwnerWhoLeavesHandsTheBoardOverOrItGoes() throws Exception {
        assertEquals(200, send("POST", "/invitations/accept", tokenJson(linkSecret(alice, CLUB)), bob).statusCode());

        assertEquals(200, send("POST", "/boards/" + CLUB + "/leave", null, alice).statusCode());
        assertEquals(BOB, jdbc.queryForObject("select owner_id from board where board_id = ?", Integer.class, CLUB));

        assertEquals(200, send("POST", "/boards", nameJson("Just me"), alice).statusCode());   // board 3, alice alone
        assertEquals(200, send("POST", "/boards/3/leave", null, alice).statusCode());
        assertEquals(0, jdbc.queryForObject("select count(*) from board where board_id = 3", Integer.class), "nobody left: it goes");
    }

    @Test
    void someBoardsCannotBeLeft() throws Exception {
        assertEquals(400, send("POST", "/boards/1/leave", null, bob).statusCode(), "bob's only board");
        assertEquals(404, send("POST", "/boards/" + CLUB + "/leave", null, bob).statusCode(), "bob is not on the club");
        assertEquals(200, send("POST", "/invitations/accept", tokenJson(linkSecret(alice, CLUB)), owner).statusCode());
        assertEquals(401, send("POST", "/boards/1/leave", null, null).statusCode());
    }

    @Test
    void boardOneIsAnOrdinaryBoardItsOwnerCanHandOver() throws Exception {
        // 3.2.0: the member named by BRIEF_OWNER_USERNAME runs board 1 until they leave it; then it
        // goes, like any board, to the member who joined it first.
        assertEquals(200, send("POST", "/invitations/accept", tokenJson(linkSecret(alice, CLUB)), owner).statusCode());
        assertEquals(200, send("POST", "/boards/1/leave", null, owner).statusCode(), "board 1 can be left by its owner");
        Integer newOwner = jdbc.queryForObject("select owner_id from board where board_id = 1", Integer.class);
        Integer firstJoined = jdbc.queryForObject("select account_id from board_member where board_id = 1 "
                + "order by joined_at, member_id fetch first 1 rows only", Integer.class);
        assertEquals(firstJoined, newOwner, "handed to the member who joined it first");
        assertEquals(1, jdbc.queryForObject("select count(*) from board where board_id = 1", Integer.class), "board 1 stays");
        assertEquals(ALICE, newOwner, "alice was invited first");
        assertTrue(mapper.readTree(send("GET", "/me", null, alice).body()).get("is_owner").asBoolean(), "the stored owner runs it now");
        assertEquals(200, send("POST", "/invitations", emailJson("carl@example.test"), alice).statusCode(), "and invites onto it");
    }

    @org.springframework.beans.factory.annotation.Autowired
    private net.onetechly.brief.service.FirstBoardOwner firstBoardOwner;

    @Test
    void theStartUpStoresTheOwnerOfBoardOneOnceAndKeepsAHandOver() throws Exception {
        firstBoardOwner.run(null);
        assertEquals(OWNER, jdbc.queryForObject("select owner_id from board where board_id = 1", Integer.class));
        jdbc.update("update board set owner_id = ? where board_id = 1", BOB); // handed over
        firstBoardOwner.run(null);
        assertEquals(BOB, jdbc.queryForObject("select owner_id from board where board_id = 1", Integer.class));
    }

    @Test
    void boardOneIsNeverDeletedEvenWhenNobodyIsLeft() throws Exception {
        assertEquals(200, send("POST", "/invitations/accept", tokenJson(linkSecret(alice, CLUB)), owner).statusCode());
        assertEquals(200, send("POST", "/boards/1/leave", null, owner).statusCode());
        assertEquals(200, send("POST", "/accounts/" + ALICE + "/deletion", "{\"password\":\"secret12\"}", alice).statusCode());
        assertEquals(200, send("POST", "/accounts/" + BOB + "/deletion", "{\"password\":\"secret12\"}", bob).statusCode());

        assertEquals(0, jdbc.queryForObject("select count(*) from board_member where board_id = 1", Integer.class));
        assertEquals(1, jdbc.queryForObject("select count(*) from board where board_id = 1", Integer.class), "board 1 stays");
        assertNull(jdbc.queryForObject("select owner_id from board where board_id = 1", Integer.class),
                "run again through the setting");
    }

    @Test
    void aBoardNobodyElseIsOnGoesWithItsOwner() throws Exception {
        post(alice, ALICE, "talking to myself", onBoard(CLUB));

        assertEquals(200, send("POST", "/accounts/" + ALICE + "/deletion", "{\"password\":\"secret12\"}", alice).statusCode());

        assertEquals(0, jdbc.queryForObject("select count(*) from board where board_id = ?", Integer.class, CLUB));
        assertEquals(0, jdbc.queryForObject("select count(*) from message where board_id = ?", Integer.class, CLUB));
        assertEquals(List.of(1), ids(send("GET", "/messages", null, bob), "message_id"), "board 1 is untouched");
    }
}
