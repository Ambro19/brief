package net.onetechly.brief.unit;

import net.onetechly.brief.repository.EmailBounceRepository;
import net.onetechly.brief.service.EmailBounces;
import net.onetechly.brief.dto.InvitationLink;
import net.onetechly.brief.dto.InvitationView;
import net.onetechly.brief.entity.Account;
import net.onetechly.brief.entity.Invitation;
import net.onetechly.brief.exception.BadRequestException;
import net.onetechly.brief.exception.ForbiddenException;
import net.onetechly.brief.exception.NotFoundException;
import net.onetechly.brief.exception.TooManyRequestsException;
import net.onetechly.brief.mail.AccountMails;
import net.onetechly.brief.mail.LogMailer;
import net.onetechly.brief.mail.Mail;
import org.mockito.ArgumentCaptor;
import net.onetechly.brief.entity.Board;
import net.onetechly.brief.entity.BoardMember;
import net.onetechly.brief.repository.AccountRepository;
import net.onetechly.brief.repository.BoardMemberRepository;
import net.onetechly.brief.repository.BoardRepository;
import net.onetechly.brief.repository.InvitationRepository;
import net.onetechly.brief.security.BoardOwner;
import net.onetechly.brief.security.BoardOwnership;
import net.onetechly.brief.service.InvitationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Invitations (2.5), without Spring and without a database. The invitation table is played by
 * a list behind a Mockito mock, as InMemoryTokens does for the links of 2.4; the post office is
 * LogMailer, which keeps what it was asked to send.
 */
class InvitationServiceTest {
    private final EmailBounceRepository bounceTable = mock(EmailBounceRepository.class);


    private static final int OWNER = 1;
    private static final int MEMBER = 2;
    /** The board of every invitation below (3.0.0); OTHER is a board the owner of BOARD does not run. */
    private static final int BOARD = 1;
    private static final int OTHER = 2;

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final List<Invitation> rows = new ArrayList<>();
    private final LogMailer mailbox = new LogMailer();
    private InvitationRepository table;
    private AccountRepository accounts;
    private BoardRepository boards;
    private BoardMemberRepository members;
    private InvitationService service;

    @BeforeEach
    void setUp() throws Exception {
        table = mock(InvitationRepository.class);
        accounts = mock(AccountRepository.class);
        boards = mock(BoardRepository.class);
        // 3.2.0: every board exists and has no stored owner unless a test says otherwise; board 1 is
        // then run through the setting, and invitations check that their board is not suspended.
        when(boards.findById(anyInt())).thenAnswer(call -> Optional.of(new Board("Board", null, 1L)));
        members = mock(BoardMemberRepository.class);
        stored(OWNER, "AmbroLum", null);
        Account gilberto = stored(MEMBER, "Gilberto", "gil@example.test");
        when(accounts.findByEmail(anyString())).thenReturn(Optional.empty());
        when(accounts.findByEmail("gil@example.test")).thenReturn(Optional.of(gilberto));
        when(members.existsByBoardIdAndAccountId(BOARD, MEMBER)).thenReturn(true);   // Gilberto is on board 1

        int[] nextId = {1};
        Field id = Invitation.class.getDeclaredField("invitationId");
        id.setAccessible(true);
        when(table.save(any(Invitation.class))).thenAnswer(call -> {
            Invitation row = call.getArgument(0);
            if (row.getInvitationId() == null) {
                id.set(row, nextId[0]++);
            }
            if (!rows.contains(row)) {
                rows.add(row);
            }
            return row;
        });
        when(table.findByTokenHash(anyString())).thenAnswer(call ->
                rows.stream().filter(row -> row.getTokenHash().equals(call.getArgument(0))).findFirst());
        when(table.findById(anyInt())).thenAnswer(call ->
                rows.stream().filter(row -> row.getInvitationId().equals(call.getArgument(0))).findFirst());
        when(table.findByBoardIdAndEmailAndUsedAtIsNull(anyInt(), anyString())).thenAnswer(call ->
                rows.stream().filter(row -> row.getBoardId().equals(call.getArgument(0))
                        && call.getArgument(1).equals(row.getEmail()) && !row.isUsed()).toList());
        when(table.findByBoardIdAndInviterIdOrderByInvitationIdDesc(anyInt(), anyInt())).thenAnswer(call -> {
            List<Invitation> mine = new ArrayList<>(rows.stream().filter(row -> row.getBoardId().equals(call.getArgument(0))
                    && row.getInviterId().equals(call.getArgument(1))).toList());
            mine.sort((a, b) -> b.getInvitationId() - a.getInvitationId());
            return mine;
        });
        when(table.countByInviterIdAndCreatedAtGreaterThan(anyInt(), anyLong())).thenAnswer(call ->
                rows.stream().filter(row -> row.getInviterId().equals(call.getArgument(0))
                        && row.getCreatedAt() > (Long) call.getArgument(1)).count());
        doAnswer(call -> {
            for (Invitation row : (Iterable<Invitation>) call.getArgument(0)) {
                rows.remove(row);
            }
            return null;
        }).when(table).deleteAll(ArgumentMatchers.<Iterable<Invitation>>any());
        doAnswer(call -> rows.remove((Invitation) call.getArgument(0))).when(table).delete(any(Invitation.class));
        // claim: the one UPDATE that checks and uses an invitation together (InvitationRepository.claim)
        when(table.claim(anyInt(), anyInt(), anyLong())).thenAnswer(call -> {
            for (Invitation row : rows) {
                if (row.getInvitationId().equals(call.getArgument(0)) && !row.isUsed()
                        && row.getExpiresAt() > (Long) call.getArgument(2)) {
                    row.markUsed(call.getArgument(2), call.getArgument(1));
                    return 1;
                }
            }
            return 0;
        });
        doAnswer(call -> rows.removeIf(row -> !row.isUsed() && row.getExpiresAt() < (Long) call.getArgument(0)))
                .when(table).deleteByUsedAtIsNullAndExpiresAtLessThan(anyLong());

        service = serviceRunBy("ambrolum");
    }

    /** The service, with board 1 run by the member this setting names (BRIEF_OWNER_USERNAME). */
    private InvitationService serviceRunBy(String firstBoardOwner) {
        return new InvitationService(table, accounts, new AccountMails(mailbox, "https://brief.example"),
                new BoardOwnership(new BoardOwner(firstBoardOwner), boards, accounts), members, boards,
                new EmailBounces(bounceTable, now::get), 7, now::get);
    }

    private Account stored(int id, String username, String email) {
        Account account = new Account(username, "hash");
        account.setAccountId(id);
        if (email != null) {
            account.setEmail(email);
        }
        when(accounts.findById(id)).thenReturn(Optional.of(account));
        return account;
    }

    /** The secret of the newest invitation mailed to this address. */
    private String secretMailedTo(String address) {
        Mail mail = mailbox.lastTo(address);
        assertNotNull(mail, "a mail to " + address);
        int at = mail.text().indexOf("/?invite=");
        assertTrue(at >= 0, mail.text());
        int from = at + "/?invite=".length();
        return mail.text().substring(from, mail.text().indexOf('\n', from));
    }

    @Test
    void theOwnerMailsAnInvitationAndOnlyAHashIsStored() {
        InvitationView view = service.invite(BOARD, OWNER, "  Maya@Example.TEST ");

        assertEquals("maya@example.test", view.email());
        assertEquals("pending", view.status());
        assertEquals(1_000_000L + 7 * 24 * 3600, view.expiresAt());
        Mail mail = mailbox.lastTo("maya@example.test");
        assertEquals("AmbroLum invited you to Brief!", mail.subject());
        assertTrue(mail.text().contains("for 7 days"), mail.text());
        String secret = secretMailedTo("maya@example.test");
        assertEquals(43, secret.length());
        assertEquals(1, rows.size());
        assertNotEquals(secret, rows.get(0).getTokenHash());
        assertTrue(rows.get(0).getTokenHash().matches("[0-9a-f]{64}"));
        assertEquals("AmbroLum", service.lookup(secret).orElseThrow().inviter());
        assertEquals("maya@example.test", service.lookup(secret).orElseThrow().email());
    }

    @Test
    void onlyTheOwnerInvites() {
        assertThrows(ForbiddenException.class, () -> service.invite(BOARD, MEMBER, "maya@example.test"));
        assertThrows(ForbiddenException.class, () -> service.createLink(BOARD, MEMBER));
        assertThrows(ForbiddenException.class, () -> service.list(BOARD, MEMBER));
        assertThrows(ForbiddenException.class, () -> service.invite(BOARD, 99, "maya@example.test"), "an account that is gone");
        assertTrue(rows.isEmpty());
        assertTrue(mailbox.recent().isEmpty());
    }

    @Test
    void noInvitationToSomethingThatIsNoAddressOrToAMember() {
        assertThrows(BadRequestException.class, () -> service.invite(BOARD, OWNER, "not an address"));
        assertThrows(BadRequestException.class, () -> service.invite(BOARD, OWNER, "GIL@example.test"), "Gilberto is already a member");
        assertTrue(rows.isEmpty());
    }

    @Test
    void invitingTheSameAddressAgainReplacesTheEarlierLink() {
        service.invite(BOARD, OWNER, "maya@example.test");
        String first = secretMailedTo("maya@example.test");
        service.invite(BOARD, OWNER, "maya@example.test");
        String second = secretMailedTo("maya@example.test");

        assertTrue(service.usable(first).isEmpty(), "only the newest mail in the inbox works");
        assertTrue(service.usable(second).isPresent());
        assertEquals(1, rows.size());
    }

    @Test
    void aLinkToPassOnNamesNoAddressAndIsShownOnce() {
        InvitationLink link = service.createLink(BOARD, OWNER);

        assertTrue(link.link().startsWith("https://brief.example/?invite="), link.link());
        assertNull(link.invitation().email());
        String secret = link.link().substring("https://brief.example/?invite=".length());
        assertNull(service.lookup(secret).orElseThrow().email());
        assertTrue(mailbox.recent().isEmpty(), "nothing is mailed");
        assertFalse(rows.get(0).getTokenHash().contains(secret));
    }

    @Test
    void anInvitationWorksOnceAndForSevenDays() {
        service.invite(BOARD, OWNER, "maya@example.test");
        String secret = secretMailedTo("maya@example.test");
        Invitation invitation = service.usable(secret).orElseThrow();

        now.addAndGet(7 * 24 * 3600 - 1);
        assertTrue(service.usable(secret).isPresent(), "still good in its last second");
        service.markUsed(invitation, 5);
        assertTrue(service.usable(secret).isEmpty(), "used");
        assertThrows(ForbiddenException.class, () -> service.markUsed(invitation, 6), "a second account cannot use it too");
        assertEquals("used", service.list(BOARD, OWNER).get(0).status());

        service.invite(BOARD, OWNER, "ben@example.test");
        String later = secretMailedTo("ben@example.test");
        now.addAndGet(7 * 24 * 3600);
        assertTrue(service.usable(later).isEmpty());
        assertEquals("expired", service.list(BOARD, OWNER).get(0).status());
        assertTrue(service.lookup(later).isEmpty());
    }

    @Test
    void anUnusedInvitationCanBeWithdrawn() {
        InvitationView pending = service.invite(BOARD, OWNER, "maya@example.test");
        String secret = secretMailedTo("maya@example.test");

        assertThrows(ForbiddenException.class, () -> service.withdraw(BOARD, MEMBER, pending.invitationId()));
        assertThrows(NotFoundException.class, () -> service.withdraw(BOARD, OWNER, 999));
        service.withdraw(BOARD, OWNER, pending.invitationId());
        assertTrue(service.usable(secret).isEmpty(), "the link stops working");

        InvitationView used = service.invite(BOARD, OWNER, "ben@example.test");
        service.markUsed(service.usable(secretMailedTo("ben@example.test")).orElseThrow(), 5);
        assertThrows(BadRequestException.class, () -> service.withdraw(BOARD, OWNER, used.invitationId()), "a used one stays as a record");
    }

    @Test
    void anInvitationSentBySomeoneElseCannotBeWithdrawn() {
        // Sent by an earlier owner, say: the owner can change (BRIEF_OWNER_USERNAME).
        Invitation byGilberto = table.save(new Invitation(BOARD, MEMBER, "ben@example.test", "hash-of-gilberto", 1_000_000L, 2_000_000L));

        assertThrows(NotFoundException.class, () -> service.withdraw(BOARD, OWNER, byGilberto.getInvitationId()));
        assertTrue(rows.contains(byGilberto));
        assertTrue(service.list(BOARD, OWNER).isEmpty(), "the list shows only what the caller sent");
    }

    @Test
    void atMostFiftyInvitationsADay() {
        for (int i = 0; i < InvitationService.DAILY_LIMIT; i++) {
            service.createLink(BOARD, OWNER);
        }
        TooManyRequestsException limit = assertThrows(TooManyRequestsException.class, () -> service.invite(BOARD, OWNER, "maya@example.test"));
        assertTrue(limit.getRetryAfterSeconds() > 0);
        assertNull(mailbox.lastTo("maya@example.test"));
        now.addAndGet(24 * 3600);
        assertDoesNotThrow(() -> service.invite(BOARD, OWNER, "maya@example.test"));
    }

    @Test
    void secretsThatAreNotInvitationsAreRefusedQuietly() {
        for (String secret : new String[] {null, "", "   ", "no-such-secret", "x".repeat(500)}) {
            assertTrue(service.usable(secret).isEmpty(), String.valueOf(secret));
            assertTrue(service.lookup(secret).isEmpty());
        }
    }

    // ------------------------------------------------------------------ after the review of 2.5.0

    @Test
    void usingAnInvitationIsOneUpdateThatTheDatabaseDecides() {
        InvitationLink link = service.createLink(BOARD, OWNER);
        String secret = link.link().substring("https://brief.example/?invite=".length());
        // Two registrations with the same link, both of which found it usable a moment ago:
        Invitation seenByFirst = service.usable(secret).orElseThrow();
        Invitation seenBySecond = service.usable(secret).orElseThrow();
        clearInvocations(table);

        service.markUsed(seenByFirst, 5);
        assertThrows(ForbiddenException.class, () -> service.markUsed(seenBySecond, 6), "the second is refused");

        verify(table, times(2)).claim(eq(seenByFirst.getInvitationId()), anyInt(), anyLong());
        verify(table, never()).save(any(Invitation.class)); // no "read, check, save": that is what let two through
        assertEquals(5, rows.get(0).getUsedBy());
    }

    @Test
    void linksFromAFormerOwnerStopWorking() {
        service.invite(BOARD, OWNER, "maya@example.test");
        String secret = secretMailedTo("maya@example.test");
        assertTrue(service.usable(secret).isPresent());

        InvitationService afterHandover = serviceRunBy("Gilberto");
        assertTrue(afterHandover.usable(secret).isEmpty(), "AmbroLum no longer runs the board");
        assertTrue(afterHandover.lookup(secret).isEmpty());
    }

    @Test
    void unusedInvitationsAreDeletedThirtyDaysAfterTheyExpire() {
        service.invite(BOARD, OWNER, "maya@example.test");
        service.invite(BOARD, OWNER, "ben@example.test");
        service.markUsed(service.usable(secretMailedTo("ben@example.test")).orElseThrow(), 5);

        now.addAndGet(7 * 24 * 3600 + InvitationService.KEEP_EXPIRED_SECONDS - 1);
        assertEquals(2, service.list(BOARD, OWNER).size(), "an expired one is still shown for 30 days");
        now.addAndGet(2);
        List<InvitationView> left = service.list(BOARD, OWNER);
        assertEquals(1, left.size(), "then Maya's address goes");
        assertEquals("ben@example.test", left.get(0).email(), "a used one stays: Ben is a member");
    }

    // ---- boards (3.0.0) ----

    @Test
    void anInvitationIsForTheBoardOfTheRequest() {
        service.invite(BOARD, OWNER, "maya@example.test");
        service.createLink(BOARD, OWNER);

        assertEquals(List.of(BOARD, BOARD), rows.stream().map(Invitation::getBoardId).toList());
    }

    @Test
    void theOwnerSettingRunsBoardOneOnly() {
        // BRIEF_OWNER_USERNAME names the person who runs board 1. On any other board they are a
        // member like everyone else, until 3.1.0 gives each board its own owner.
        assertThrows(ForbiddenException.class, () -> service.invite(OTHER, OWNER, "maya@example.test"));
        assertThrows(ForbiddenException.class, () -> service.createLink(OTHER, OWNER));
        assertThrows(ForbiddenException.class, () -> service.list(OTHER, OWNER));
        assertTrue(rows.isEmpty());
    }

    @Test
    void anInvitationOfAnotherBoardIsNeitherListedNorWithdrawnHere() {
        Invitation elsewhere = table.save(new Invitation(OTHER, OWNER, "ben@example.test", "hash-elsewhere", 1_000_000L, 2_000_000L));

        assertTrue(service.list(BOARD, OWNER).isEmpty());
        assertThrows(NotFoundException.class, () -> service.withdraw(BOARD, OWNER, elsewhere.getInvitationId()));
        assertTrue(rows.contains(elsewhere));
    }

    @Test
    void anInvitationForAnotherBoardIsNotUsable() throws Exception {
        service.invite(BOARD, OWNER, "ben@example.test");
        String secret = secretMailedTo("ben@example.test");
        assertTrue(service.usable(secret).isPresent());
        // No call makes an invitation for another board in 3.0.0; this one is moved there by hand.
        Field board = Invitation.class.getDeclaredField("boardId");
        board.setAccessible(true);
        board.set(rows.get(0), OTHER);

        assertTrue(service.usable(secret).isEmpty(), "the owner setting runs board 1 only");
        assertTrue(service.lookup(secret).isEmpty());
    }

    @Test
    void aNewInvitationReplacesOnlyEarlierOnesForTheSameBoard() {
        Invitation elsewhere = table.save(new Invitation(OTHER, OWNER, "maya@example.test", "hash-elsewhere", 1_000_000L, 2_000_000L));

        service.invite(BOARD, OWNER, "maya@example.test");

        assertTrue(rows.contains(elsewhere), "an invitation to another board is a different invitation");
        assertEquals(2, rows.size());
    }

    // ---- boards of their own (3.1.0) ----

    private static final int ZOE = 3;

    /** Board OTHER is "Team", run by Gilberto (MEMBER), who is its only member so far. */
    private void gilbertoRunsTeam() {
        when(boards.findById(OTHER)).thenReturn(Optional.of(new Board("Team", MEMBER, 1L)));
        when(members.existsByBoardIdAndAccountId(OTHER, MEMBER)).thenReturn(true);
    }

    @Test
    void theOwnerOfACreatedBoardInvitesOntoIt() {
        gilbertoRunsTeam();

        InvitationView view = service.invite(OTHER, MEMBER, "zoe@example.test");

        assertEquals("pending", view.status());
        assertEquals(OTHER, rows.get(0).getBoardId());
        Mail mail = mailbox.lastTo("zoe@example.test");
        assertEquals("Gilberto invited you to a board on Brief!", mail.subject(), "no board name in the subject");
        assertTrue(mail.text().contains("Gilberto has invited you to \"Team\" on Brief!"), mail.text());
        assertTrue(mail.text().contains("To create your account"), mail.text());
        assertTrue(service.lookup(secretMailedTo("zoe@example.test")).map(info -> info.board().equals("Team")).orElse(false));
        // and the owner of board 1 is nobody special on it
        assertThrows(ForbiddenException.class, () -> service.invite(OTHER, OWNER, "ben@example.test"));
        assertThrows(ForbiddenException.class, () -> service.list(OTHER, OWNER));
    }

    @Test
    void someoneWithAnAccountOnAnotherBoardIsAskedToSignInAndJoin() {
        gilbertoRunsTeam();
        Account zoe = stored(ZOE, "Zoe", "zoe@example.test");
        zoe.setEmailVerifiedAt(1L);
        when(accounts.findByEmail("zoe@example.test")).thenReturn(Optional.of(zoe));   // Zoe is on board 1 only

        service.invite(OTHER, MEMBER, "zoe@example.test");

        Mail mail = mailbox.lastTo("zoe@example.test");
        assertTrue(mail.text().contains("You already have an account"), mail.text());
        assertFalse(mail.text().contains("already confirmed"), mail.text());
        assertTrue(service.lookup(secretMailedTo("zoe@example.test")).orElseThrow().hasAccount());
        // ...but a member of the board itself is still refused
        assertThrows(BadRequestException.class, () -> service.invite(BOARD, OWNER, "gil@example.test"));
    }

    @Test
    void aSignedInMemberAcceptsAnInvitationMailedToTheirConfirmedAddress() {
        gilbertoRunsTeam();
        Account zoe = stored(ZOE, "Zoe", "zoe@example.test");
        zoe.setEmailVerifiedAt(1L);
        when(accounts.findByEmail("zoe@example.test")).thenReturn(Optional.of(zoe));
        service.invite(OTHER, MEMBER, "zoe@example.test");

        assertEquals(OTHER, service.accept(secretMailedTo("zoe@example.test"), ZOE));

        ArgumentCaptor<BoardMember> joined = ArgumentCaptor.forClass(BoardMember.class);
        verify(members).save(joined.capture());
        assertEquals(OTHER, joined.getValue().getBoardId());
        assertEquals(ZOE, joined.getValue().getAccountId());
        assertTrue(rows.get(0).isUsed(), "an invitation works once");
        assertThrows(BadRequestException.class, () -> service.accept(secretMailedTo("zoe@example.test"), ZOE));
    }

    @Test
    void aMailedInvitationIsForItsInboxOnly() {
        gilbertoRunsTeam();
        Account zoe = stored(ZOE, "Zoe", "zoe@example.test");   // address not confirmed
        service.invite(OTHER, MEMBER, "maya@example.test");
        String secret = secretMailedTo("maya@example.test");

        assertThrows(ForbiddenException.class, () -> service.accept(secret, ZOE), "Zoe is not maya@example.test");
        service.invite(OTHER, MEMBER, "zoe@example.test");
        assertThrows(ForbiddenException.class, () -> service.accept(secretMailedTo("zoe@example.test"), ZOE),
                "Zoe has not confirmed that address");
        verify(members, never()).save(any(BoardMember.class));
        assertNotNull(zoe);
    }

    @Test
    void aLinkToPassOnWorksForWhoeverHoldsIt() {
        gilbertoRunsTeam();
        stored(ZOE, "Zoe", null);
        String link = service.createLink(OTHER, MEMBER).link();
        String secret = link.substring(link.indexOf("/?invite=") + "/?invite=".length());

        assertEquals(OTHER, service.accept(secret, ZOE));
        verify(members).save(any(BoardMember.class));
    }

    @Test
    void acceptingABoardOneIsAlreadyOnChangesNothing() {
        gilbertoRunsTeam();
        String link = service.createLink(OTHER, MEMBER).link();
        String secret = link.substring(link.indexOf("/?invite=") + "/?invite=".length());

        assertEquals(OTHER, service.accept(secret, MEMBER));   // Gilberto runs it, so he is on it

        verify(members, never()).save(any(BoardMember.class));
        assertFalse(rows.get(0).isUsed(), "the link stays for someone who needs it");
    }

    @Test
    void anInvitationStopsWorkingWhenItsSenderNoLongerRunsTheBoard() {
        gilbertoRunsTeam();
        service.invite(OTHER, MEMBER, "zoe@example.test");
        String secret = secretMailedTo("zoe@example.test");
        assertTrue(service.usable(secret).isPresent());

        when(boards.findById(OTHER)).thenReturn(Optional.of(new Board("Team", ZOE, 1L)));   // someone else runs it now

        assertTrue(service.usable(secret).isEmpty());
    }

    @Test
    void anAddressWhoseAccountIsNotConfirmedIsNotToldToSignIn() {
        // Only an account with that address confirmed could accept, so the mail does not promise it.
        gilbertoRunsTeam();
        Account zoe = stored(ZOE, "Zoe", "zoe@example.test");
        when(accounts.findByEmail("zoe@example.test")).thenReturn(Optional.of(zoe));

        service.invite(OTHER, MEMBER, "zoe@example.test");

        assertFalse(mailbox.lastTo("zoe@example.test").text().contains("You already have an account"));
        assertFalse(service.lookup(secretMailedTo("zoe@example.test")).orElseThrow().hasAccount());
    }

    @Test
    void theOwnerOfACreatedBoardSendsFewerInvitationsADay() {
        gilbertoRunsTeam();
        for (int i = 0; i < InvitationService.CREATED_BOARD_DAILY_LIMIT; i++) {
            service.createLink(OTHER, MEMBER);
        }
        assertThrows(TooManyRequestsException.class, () -> service.createLink(OTHER, MEMBER));
    }
}
