package net.onetechly.brief.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import net.onetechly.brief.service.BoardMembershipRepair;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Boards (3.0.0): a member of one board cannot read, post to, mention or invite into another.
 *
 * Set up as on briefmessage.net: strict mode, a closed board, the seed account testuser1 as its
 * owner. Before each test the owner invites alice and bob onto board 1; then a second board is
 * made and bob is moved onto it. 3.0.0 has no endpoint that creates a board (3.1.0 adds one), so
 * the test does it in SQL, the way 3.1.0 will (see ApiTestBase.createBoard).
 *
 *   board 1:  testuser1 (account 1, the owner), alice (account 2); message 1 is the seed post
 *   board 2:  bob (account 3)
 *
 * Every other test class runs on board 1 alone and checks that nothing a member sees changed.
 * This one checks the walls between boards, through the API only, as a client would.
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
                "spring.datasource.url=${BRIEF_TEST_DB_URL:jdbc:h2:mem:brief-boards;DB_CLOSE_DELAY=-1}",
                "spring.datasource.username=${BRIEF_TEST_DB_USER:sa}",
                "spring.datasource.password=${BRIEF_TEST_DB_PASSWORD:sa}"})
class BoardIsolationTest extends ApiTestBase {

    private static final int OWNER = 1;
    private static final int ALICE = 2;
    private static final int BOB = 3;

    @Autowired
    private BoardMembershipRepair repair;

    private int secondBoard;
    private String alice;   // login tokens
    private String bob;

    /** The owner invites this person by mail; they join with the link. Returns their login token. */
    private String invitedMember(String username) throws Exception {
        String email = username + "@example.test";
        String owner = loginToken("testuser1", "password");
        assertEquals(200, send("POST", "/invitations", emailJson(email), owner).statusCode());
        String secret = secretMailedTo(email, "invite");
        assertEquals(200, send("POST", "/register", registrationJson(username, "secret12", null, secret), null).statusCode());
        return loginToken(username, "secret12");
    }

    @BeforeEach
    void twoBoards() throws Exception {
        alice = invitedMember("alice");                       // account 2, board 1
        String bobsToken = invitedMember("bob");              // account 3, board 1 for now
        secondBoard = createBoard("Second board");
        moveToBoard(BOB, secondBoard);
        bob = loginToken("bob", "secret12");                  // (the token itself does not name a board)
        assertNotNull(bobsToken);
    }

    /** Posts as this member and returns the new message id. */
    private int post(String token, int author, String text) throws Exception {
        HttpResponse<String> response = send("POST", "/messages", messageJson(author, text, 1796860800L), token);
        assertEquals(200, response.statusCode(), text);
        return mapper.readTree(response.body()).get("message_id").asInt();
    }

    /** The ids in a JSON list of messages or accounts. */
    private List<Integer> ids(String json, String field) throws Exception {
        List<Integer> ids = new ArrayList<>();
        for (JsonNode node : mapper.readTree(json)) {
            ids.add(node.get(field).asInt());
        }
        return ids;
    }

    private List<Integer> messageIds(String path, String token) throws Exception {
        HttpResponse<String> response = send("GET", path, null, token);
        assertEquals(200, response.statusCode(), path);
        return ids(response.body(), "message_id");
    }

    // ---- reading ----

    @Test
    void eachBoardReadsOnlyItsOwnPosts() throws Exception {
        int alicesPost = post(alice, ALICE, "hello from board one");
        int bobsPost = post(bob, BOB, "hello from board two");

        assertEquals(List.of(1, alicesPost), messageIds("/messages", alice));
        assertEquals(List.of(bobsPost), messageIds("/messages", bob));
        // paged, newest first: the same walls
        assertEquals(List.of(alicesPost, 1), messageIds("/messages?limit=10", alice));
        assertEquals(List.of(bobsPost), messageIds("/messages?limit=10", bob));
        assertEquals(List.of(), messageIds("/messages?before=" + bobsPost, bob), "board 1's older posts are not below bob's");
    }

    @Test
    void aPostOfAnotherBoardAnswersAsIfItDidNotExist() throws Exception {
        int bobsPost = post(bob, BOB, "only for board two");

        HttpResponse<String> fromBoardOne = send("GET", "/messages/" + bobsPost, null, alice);
        assertEquals(200, fromBoardOne.statusCode());
        assertEquals("", fromBoardOne.body(), "the same answer as for a message that does not exist");
        assertEquals("", send("GET", "/messages/1", null, bob).body());
    }

    @Test
    void theDirectoryListsTheMembersOfTheCallersBoard() throws Exception {
        assertEquals(List.of(OWNER, ALICE), ids(send("GET", "/accounts", null, alice).body(), "account_id"));
        assertEquals(List.of(BOB), ids(send("GET", "/accounts", null, bob).body(), "account_id"));

        assertEquals(404, send("GET", "/accounts/" + BOB, null, alice).statusCode());
        assertEquals(404, send("GET", "/accounts/" + ALICE, null, bob).statusCode());
        assertEquals(200, send("GET", "/accounts/" + BOB, null, bob).statusCode());
    }

    @Test
    void aMembersPostsAndMentionsAreReadOnTheirBoardOnly() throws Exception {
        int bobsPost = post(bob, BOB, "bob on board two");

        assertEquals(List.of(bobsPost), messageIds("/accounts/" + BOB + "/messages", bob));
        assertEquals(List.of(bobsPost), messageIds("/accounts/" + BOB + "/messages?limit=5", bob));

        assertEquals(List.of(), messageIds("/accounts/" + BOB + "/messages", alice));
        assertEquals(List.of(), messageIds("/accounts/" + BOB + "/messages?limit=5", alice));
        assertEquals(404, send("GET", "/accounts/" + BOB + "/mentions", null, alice).statusCode());
        assertEquals(404, send("GET", "/accounts/" + BOB + "/mentions?limit=5", null, alice).statusCode());
        assertEquals(404, send("GET", "/accounts/" + ALICE + "/mentions", null, bob).statusCode());
    }

    // ---- writing ----

    @Test
    void aPostOfAnotherBoardCannotBeEditedOrDeleted() throws Exception {
        int alicesPost = post(alice, ALICE, "alice on board one");
        // The post is alice's, but bob may not even learn that: to him there is no such post.
        // (Had he been told 403, he would know it exists.) Alice's own token on bob's post, likewise.
        int bobsPost = post(bob, BOB, "bob on board two");

        assertEquals(400, send("PATCH", "/messages/" + bobsPost, textJson("changed by alice"), alice).statusCode());
        HttpResponse<String> deleted = send("DELETE", "/messages/" + bobsPost, null, alice);
        assertEquals(200, deleted.statusCode());
        assertEquals("", deleted.body(), "nothing was deleted");

        assertEquals(List.of(bobsPost), messageIds("/messages", bob), "bob's post is still there");
        assertEquals(List.of(1, alicesPost), messageIds("/messages", alice));
    }

    @Test
    void aMemberCannotPostForSomeoneOnAnotherBoard() throws Exception {
        // Strict mode already refuses writing for someone else (403); the board is checked on top.
        assertEquals(403, send("POST", "/messages", messageJson(ALICE, "pretending", 1L), bob).statusCode());
        assertEquals(List.of(1), messageIds("/messages", alice));
    }

    // ---- mentions ----

    @Test
    void aNameOnOneBoardDoesNotMentionAMemberOfAnother() throws Exception {
        int bobsPost = post(bob, BOB, "hi alice, are you there?");
        int alicesPost = post(alice, ALICE, "hi bob, are you there?");

        assertEquals(0, jdbc.queryForObject("select count(*) from mention where message_id in (?, ?)", Integer.class,
                bobsPost, alicesPost), "neither post mentions anyone: the name belongs to someone on the other board");
        assertEquals(List.of(), messageIds("/accounts/" + ALICE + "/mentions", alice));
        assertEquals(List.of(), messageIds("/accounts/" + BOB + "/mentions", bob));
    }

    @Test
    void aMentionOnTheSameBoardStillWorks() throws Exception {
        int alicesPost = post(alice, ALICE, "testuser1, look at this");

        String owner = loginToken("testuser1", "password");
        assertEquals(List.of(alicesPost), messageIds("/accounts/" + OWNER + "/mentions", owner));
    }

    // ---- invitations ----

    @Test
    void anInvitationForABoardTheOwnerDoesNotRunIsNotUsable() throws Exception {
        String owner = loginToken("testuser1", "password");
        assertEquals(200, send("POST", "/invitations", emailJson("carol@example.test"), owner).statusCode());
        String secret = secretMailedTo("carol@example.test", "invite");
        // No API call makes such an invitation in 3.0.0; this one is moved to board 2 by hand.
        // BRIEF_OWNER_USERNAME runs board 1, so its invitations count only for board 1 (independent review).
        jdbc.update("update invitation set board_id = ? where email = ?", secondBoard, "carol@example.test");

        assertEquals(400, send("POST", "/invitations/lookup", tokenJson(secret), null).statusCode());
        assertEquals(403, send("POST", "/register", registrationJson("carol", "secret12", null, secret), null).statusCode());
        assertEquals(0, jdbc.queryForObject("select count(*) from account where username = 'carol'", Integer.class));
        // (That a newcomer joins the board of their invitation is AccountServiceTest's: 3.1.0 makes it reachable here.)
    }

    @Test
    void anAccountTheOldVersionLeftOnNoBoardIsPutOnBoardOneAtTheNextStart() throws Exception {
        // As 2.9.2 would leave an account it created during the deploy: no board_member row.
        jdbc.update("delete from board_member where account_id = ?", ALICE);
        assertEquals(403, send("GET", "/messages", null, alice).statusCode());

        repair.run(null);   // what the next start of the application does

        assertEquals(1, boardOf(ALICE));
        assertEquals(secondBoard, boardOf(BOB), "a member who is on a board stays where they are");
        assertEquals(200, send("GET", "/messages", null, alice).statusCode());
        repair.run(null);   // safe to repeat
        assertEquals(1, jdbc.queryForObject("select count(*) from board_member where account_id = ?", Integer.class, ALICE));
    }

    @Test
    void theOwnersListShowsTheInvitationsOfTheirBoardOnly() throws Exception {
        String owner = loginToken("testuser1", "password");
        int before = mapper.readTree(send("GET", "/invitations", null, owner).body()).size();   // alice's and bob's
        assertEquals(200, send("POST", "/invitations", emailJson("dan@example.test"), owner).statusCode());
        jdbc.update("update invitation set board_id = ? where email = ?", secondBoard, "dan@example.test");

        assertEquals(before, mapper.readTree(send("GET", "/invitations", null, owner).body()).size());
        int dans = jdbc.queryForObject("select invitation_id from invitation where email = ?", Integer.class, "dan@example.test");
        assertEquals(404, send("DELETE", "/invitations/" + dans, null, owner).statusCode());
    }

    @Test
    void onlyTheOwnerOfBoardOneInvites() throws Exception {
        // BRIEF_OWNER_USERNAME runs board 1. Bob, on board 2, is no owner of anything (3.1.0 changes that).
        assertEquals(403, send("POST", "/invitations", emailJson("eve@example.test"), bob).statusCode());
        assertEquals(403, send("POST", "/invitations/link", null, bob).statusCode());
        assertEquals(403, send("GET", "/invitations", null, bob).statusCode());
    }

    // ---- accounts ----

    @Test
    void anAccountOnNoBoardIsRefusedRatherThanShownBoardOne() throws Exception {
        jdbc.update("delete from board_member where account_id = ?", ALICE);

        assertEquals(403, send("GET", "/messages", null, alice).statusCode());
        assertEquals(403, send("GET", "/accounts", null, alice).statusCode());
    }

    @Test
    void deletingAnAccountTakesItsPostsAndItsMembershipWithIt() throws Exception {
        post(bob, BOB, "about to leave");

        assertEquals(200, send("POST", "/accounts/" + BOB + "/deletion", "{\"password\":\"secret12\"}", bob).statusCode());

        assertEquals(0, jdbc.queryForObject("select count(*) from message where board_id = ?", Integer.class, secondBoard));
        assertEquals(0, jdbc.queryForObject("select count(*) from board_member where account_id = ?", Integer.class, BOB));
        assertEquals(List.of(1), messageIds("/messages", alice), "board 1 is untouched");
    }
}
