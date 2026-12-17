package net.onetechly.brief.unit;

import net.onetechly.brief.service.EmailBounces;
import net.onetechly.brief.dto.AccountResponse;
import net.onetechly.brief.dto.Credentials;
import net.onetechly.brief.dto.PublicAccount;
import net.onetechly.brief.dto.Registration;
import net.onetechly.brief.entity.Account;
import net.onetechly.brief.exception.BadRequestException;
import net.onetechly.brief.exception.ForbiddenException;
import net.onetechly.brief.exception.NotFoundException;
import net.onetechly.brief.exception.UnauthorizedException;
import net.onetechly.brief.entity.BoardMember;
import net.onetechly.brief.repository.AccountRepository;
import net.onetechly.brief.repository.BoardMemberRepository;
import net.onetechly.brief.security.AuthMode;
import net.onetechly.brief.security.BoardAccess;
import net.onetechly.brief.security.BoardOwner;
import net.onetechly.brief.security.Signup;
import net.onetechly.brief.service.BoardService;
import net.onetechly.brief.security.EmailPolicy;
import net.onetechly.brief.security.PasswordPolicy;
import net.onetechly.brief.security.UsernamePolicy;
import net.onetechly.brief.service.AccountEmailService;
import net.onetechly.brief.service.AccountService;
import net.onetechly.brief.service.InvitationService;
import net.onetechly.brief.entity.Invitation;
import net.onetechly.brief.util.PasswordHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests the account rules with a Mockito mock in place of the repository: no Spring, no database.
 * The mock answers what each test tells it to, and records how it was called.
 */
class AccountServiceTest {
    private final EmailBounces bounces = mock(EmailBounces.class);


    private AccountRepository accounts;
    private AccountEmailService emailService;
    private BoardService boardService;
    private InvitationService invitations;
    private AccountService service;
    private BoardMemberRepository members;

    @BeforeEach
    void setUp() {
        accounts = mock(AccountRepository.class);
        members = mock(BoardMemberRepository.class);
        emailService = mock(AccountEmailService.class);
        boardService = mock(BoardService.class);
        invitations = mock(InvitationService.class);
        when(invitations.usable(any())).thenReturn(Optional.empty());
        when(invitations.now()).thenReturn(1_000_000L);
        service = serviceFor("strict", "open");
    }

    /** The service as Spring would build it for this mode and this invitation code ("" = an open board). */
    private AccountService serviceFor(String mode, String board) {
        return serviceFor(mode, board, "");
    }

    /** 3.2.0: and this sign-up setting ("open" or "invitation"). */
    private AccountService serviceFor(String mode, String board, String signup) {
        AuthMode authMode = new AuthMode(mode);
        return new AccountService(accounts, new UsernamePolicy(authMode), new PasswordPolicy(authMode),
                new EmailPolicy(authMode), new BoardAccess(authMode, board, ""), emailService,
                invitations, new BoardOwner("AmbroLum"), bounces, members, new Signup(signup), boardService);
    }

    /**
     * A registration that is fine apart from what the test itself varies: strict mode asks for
     * an email address, so the tests about names and passwords give a valid one.
     */
    private static Registration registration(String username, String password) {
        return Registration.of(username, password, "member@example.test");
    }

    /** Makes the mock behave like the database on insert: it hands back the same object with an id. */
    private void savingAssignsId(int id) {
        when(accounts.save(any(Account.class))).thenAnswer(invocation -> {
            Account account = invocation.getArgument(0);
            account.setAccountId(id);
            return account;
        });
    }

    private static Account existing(int id, String username, String storedPassword) {
        Account account = new Account(username, storedPassword);
        account.setAccountId(id);
        return account;
    }

    @Test
    void registerReturnsAccountWithIdAndTheSubmittedPassword() {
        when(accounts.findByUsernameKey("ambroise")).thenReturn(Optional.empty());
        savingAssignsId(1);

        AccountResponse created = service.register(registration("ambroise", "secret12"));

        assertEquals(new AccountResponse(1, "ambroise", "secret12"), created);
    }

    @Test
    void registerStoresAHashNotThePassword() {
        when(accounts.findByUsernameKey("ambroise")).thenReturn(Optional.empty());
        savingAssignsId(1);

        service.register(registration("ambroise", "secret12"));

        ArgumentCaptor<Account> saved = ArgumentCaptor.forClass(Account.class);
        verify(accounts).save(saved.capture());
        assertNotEquals("secret12", saved.getValue().getPassword());
        assertTrue(PasswordHasher.isHashed(saved.getValue().getPassword()));
    }

    @Test
    void registerRejectsDuplicateUsername() {
        when(accounts.findByUsernameKey("ambroise")).thenReturn(Optional.of(existing(1, "ambroise", "x")));

        assertThrows(BadRequestException.class, () -> service.register(registration("ambroise", "another1")));
        verify(accounts, never()).save(any(Account.class));
    }

    @Test
    void theBoardOwnersNameIsNeverFreeEvenBeforeThatAccountExists() {
        // Review of 2.5.0: on an open board, a stranger who registered "ambrolum" first would run the board.
        when(accounts.findByUsernameKey(any())).thenReturn(Optional.empty());
        savingAssignsId(1);

        assertThrows(BadRequestException.class, () -> service.register(registration("ambrolum", "secret12")));
        assertThrows(BadRequestException.class, () -> service.register(registration("AMBROLUM", "secret12")));
        verify(accounts, never()).save(any(Account.class));
        assertEquals(1, service.register(registration("ambrolum2", "secret12")).accountId(), "a similar name is fine");
    }

    // ---- usernames are one name whatever the capitals (2.3) ----

    @Test
    void registerRejectsANameThatDiffersOnlyInCapitals() {
        // "ambroise" exists. The service must ask the repository for the lower-case key, whatever was typed.
        when(accounts.findByUsernameKey("ambroise")).thenReturn(Optional.of(existing(1, "ambroise", "x")));

        assertThrows(BadRequestException.class, () -> service.register(registration("Ambroise", "another1")));
        assertThrows(BadRequestException.class, () -> service.register(registration("AMBROISE", "another1")));
        verify(accounts, never()).save(any(Account.class));
    }

    @Test
    void registerStoresTheNameAsTypedAndItsLowerCaseKey() {
        when(accounts.findByUsernameKey("maya_zo")).thenReturn(Optional.empty());
        savingAssignsId(1);

        AccountResponse created = service.register(registration("Maya_Zo", "secret12"));

        assertEquals("Maya_Zo", created.username(), "the name is shown as it was typed");
        ArgumentCaptor<Account> saved = ArgumentCaptor.forClass(Account.class);
        verify(accounts).save(saved.capture());
        assertEquals("Maya_Zo", saved.getValue().getUsername());
        assertEquals("maya_zo", saved.getValue().getUsernameKey());
    }

    @Test
    void authenticateHandsBackTheVeryAccountWhosePasswordItChecked() {
        Account stored = existing(1, "Maya_Zo", PasswordHasher.hash("secret12"));
        stored.endAllSessions();
        stored.endAllSessions();
        when(accounts.findByUsernameKey("maya_zo")).thenReturn(Optional.of(stored));

        Account checked = service.authenticate(new Credentials("maya_zo", "secret12"));

        // The login token is made from this object: its token generation belongs to the password that matched.
        assertSame(stored, checked);
        assertEquals(2, checked.getTokenVersion());
        assertThrows(UnauthorizedException.class, () -> service.authenticate(new Credentials("maya_zo", "wrong")));
    }

    @Test
    void loginFindsTheAccountWhateverCapitalsAreTyped() {
        Account stored = existing(1, "Maya_Zo", PasswordHasher.hash("secret12"));
        when(accounts.findByUsernameKey("maya_zo")).thenReturn(Optional.of(stored));

        // The answer carries the name as it was registered, not as it was typed at sign-in.
        assertEquals(new AccountResponse(1, "Maya_Zo", "secret12"), service.login(new Credentials("MAYA_ZO", "secret12")));
        assertEquals(new AccountResponse(1, "Maya_Zo", "secret12"), service.login(new Credentials(" maya_zo ", "secret12")));
        // The password stays exact.
        assertThrows(UnauthorizedException.class, () -> service.login(new Credentials("maya_zo", "SECRET12")));
    }

    @Test
    void theKeyIsLowerCaseWithoutSurroundingSpacesAndFollowsARename() {
        assertEquals("maya_zo", Account.keyOf("  Maya_ZO "));
        assertNull(Account.keyOf(null));

        Account account = new Account("First", "hash");
        assertEquals("first", account.getUsernameKey());
        account.setUsername("Second");
        assertEquals("second", account.getUsernameKey(), "changing the name changes the key with it");
    }

    @Test
    void registerRejectsANameTheStrictRuleDoesNotAllowWithoutTouchingTheDatabase() {
        assertThrows(BadRequestException.class, () -> service.register(registration("ab", "secret12")));
        assertThrows(BadRequestException.class, () -> service.register(registration("two words", "secret12")));
        verify(accounts, never()).findByUsernameKey(any());
        verify(accounts, never()).save(any(Account.class));
    }

    @Test
    void registerRejectsAWeakPasswordInStrictModeWithoutTouchingTheDatabase() {
        assertThrows(BadRequestException.class, () -> service.register(registration("ambroise", "password")));
        assertThrows(BadRequestException.class, () -> service.register(registration("ambroise", "abc1")));
        verify(accounts, never()).save(any(Account.class));
    }

    @Test
    void registerAcceptsAFourCharacterPasswordInCompatMode() {
        AccountService compat = serviceFor("compat", "open");
        when(accounts.findByUsernameKey("ambroise")).thenReturn(Optional.empty());
        savingAssignsId(1);

        assertEquals(new AccountResponse(1, "ambroise", "pass"), compat.register(Registration.of("ambroise", "pass")));
    }

    @Test
    void registerLosingARaceForTheSameNameIsABadRequest() {
        when(accounts.findByUsernameKey("ambroise")).thenReturn(Optional.empty());
        when(accounts.save(any(Account.class))).thenThrow(new DataIntegrityViolationException("unique username"));

        assertThrows(BadRequestException.class, () -> service.register(registration("ambroise", "secret12")));
    }

    @Test
    void loginSucceedsWithTheRightPassword() {
        Account stored = existing(1, "ambroise", PasswordHasher.hash("secret12"));
        when(accounts.findByUsernameKey("ambroise")).thenReturn(Optional.of(stored));

        assertEquals(new AccountResponse(1, "ambroise", "secret12"), service.login(new Credentials("ambroise", "secret12")));
    }

    @Test
    void loginFailsWithWrongPasswordOrUnknownUser() {
        Account stored = existing(1, "ambroise", PasswordHasher.hash("secret12"));
        when(accounts.findByUsernameKey("ambroise")).thenReturn(Optional.of(stored));
        when(accounts.findByUsernameKey("nobody")).thenReturn(Optional.empty());

        assertThrows(UnauthorizedException.class, () -> service.login(new Credentials("ambroise", "wrong")));
        assertThrows(UnauthorizedException.class, () -> service.login(new Credentials("nobody", "secret12")));
        assertThrows(UnauthorizedException.class, () -> service.login(new Credentials("ambroise", null)));
        assertThrows(UnauthorizedException.class, () -> service.login(new Credentials(null, "secret12")));
    }

    @Test
    void aUsernameContainingTheNulCharacterIsAnOrdinaryFailedLoginAndNeverReachesTheDatabase() {
        // PostgreSQL refuses to compare text that contains this character; the service must not ask it to.
        assertThrows(UnauthorizedException.class, () -> service.login(new Credentials("ambro\u0000ise", "secret12")));
        verify(accounts, never()).findByUsernameKey(any());
    }

    @Test
    void legacyPlainTextPasswordWorksOnceThenIsUpgradedToAHash() {
        Account legacy = existing(1, "testuser1", "password"); // as in the seed data
        when(accounts.findByUsernameKey("testuser1")).thenReturn(Optional.of(legacy));

        assertEquals(new AccountResponse(1, "testuser1", "password"), service.login(new Credentials("testuser1", "password")));
        verify(accounts).save(legacy);
        assertTrue(PasswordHasher.isHashed(legacy.getPassword()), "stored value should now be a hash");

        // and it keeps working after the upgrade
        assertNotNull(service.login(new Credentials("testuser1", "password")));
        assertThrows(UnauthorizedException.class, () -> service.login(new Credentials("testuser1", "Password")));
    }

    @Test
    void legacyPasswordIsNotUpgradedOnAFailedLogin() {
        Account legacy = existing(1, "testuser1", "password");
        when(accounts.findByUsernameKey("testuser1")).thenReturn(Optional.of(legacy));

        assertThrows(UnauthorizedException.class, () -> service.login(new Credentials("testuser1", "nope")));
        assertEquals("password", legacy.getPassword());
        verify(accounts, never()).save(any(Account.class));
    }

    @Test
    void publicDirectoryNeverContainsPasswords() {
        when(accounts.findMembersOf(1))
                .thenReturn(List.of(existing(1, "ambroise", "hash-1"), existing(2, "john", "hash-2")));
        when(accounts.findMemberOf(2, 1)).thenReturn(Optional.of(existing(2, "john", "hash-2")));
        when(accounts.findMemberOf(99, 1)).thenReturn(Optional.empty());

        assertEquals(List.of(new PublicAccount(1, "ambroise"), new PublicAccount(2, "john")), service.listPublicAccounts(1));
        assertEquals(new PublicAccount(2, "john"), service.getPublicAccount(1, 2));
        assertThrows(NotFoundException.class, () -> service.getPublicAccount(1, 99));
    }

    @Test
    void theDirectoryIsTheBoardsMembersOnly() {
        // 3.0.0: john exists, but on board 2; board 1 does not know him.
        when(accounts.findMembersOf(1)).thenReturn(List.of(existing(1, "ambroise", "hash-1")));
        when(accounts.findMemberOf(2, 1)).thenReturn(Optional.empty());

        assertEquals(List.of(new PublicAccount(1, "ambroise")), service.listPublicAccounts(1));
        assertThrows(NotFoundException.class, () -> service.getPublicAccount(1, 2));
    }

    // ---- email and the invitation code (2.4) ----

    @Test
    void registerStoresTheAddressInLowerCaseUnconfirmedAndStartsTheConfirmation() {
        savingAssignsId(5);

        service.register(Registration.of("ambroise", "secret12", "  Ambroise@Example.Test "));

        ArgumentCaptor<Account> saved = ArgumentCaptor.forClass(Account.class);
        verify(accounts).save(saved.capture());
        assertEquals("ambroise@example.test", saved.getValue().getEmail());
        assertFalse(saved.getValue().isEmailVerified());
        assertTrue(saved.getValue().isWaitingForVerification());
        verify(emailService).startVerification(saved.getValue());
    }

    @Test
    void strictModeRefusesARegistrationWithoutAUsableAddress() {
        assertThrows(BadRequestException.class, () -> service.register(Registration.of("ambroise", "secret12")));
        assertThrows(BadRequestException.class, () -> service.register(Registration.of("ambroise", "secret12", "   ")));
        assertThrows(BadRequestException.class, () -> service.register(Registration.of("ambroise", "secret12", "not-an-address")));
        verify(accounts, never()).save(any(Account.class));
        verify(emailService, never()).startVerification(any(Account.class));
    }

    @Test
    void registerRejectsAnAddressThatAnotherAccountHas() {
        when(accounts.findByEmail("taken@example.test")).thenReturn(Optional.of(existing(1, "first", "hash")));

        assertThrows(BadRequestException.class, () -> service.register(Registration.of("second", "secret12", "Taken@example.test")));
        verify(accounts, never()).save(any(Account.class));
    }

    @Test
    void compatModeNeedsNoAddressAndSendsNoMailWithoutOne() {
        AccountService compat = serviceFor("compat", "open");
        savingAssignsId(1);

        compat.register(Registration.of("ambroise", "pass"));

        ArgumentCaptor<Account> saved = ArgumentCaptor.forClass(Account.class);
        verify(accounts).save(saved.capture());
        assertNull(saved.getValue().getEmail());
        assertFalse(saved.getValue().isWaitingForVerification(), "no address: nothing to wait for");
        verify(emailService, never()).startVerification(any(Account.class));
        // an address that is given must still be one
        assertThrows(BadRequestException.class, () -> compat.register(Registration.of("other", "pass", "not-an-address")));
    }

    @Test
    void onAClosedBoardTheInvitationIsCheckedBeforeAnythingElse() {
        AccountService closed = serviceFor("strict", "closed");
        savingAssignsId(1);

        assertThrows(ForbiddenException.class, () -> closed.register(Registration.of("ambroise", "secret12", "a@example.test")));
        assertThrows(ForbiddenException.class, () -> closed.register(new Registration("ambroise", "secret12", "a@example.test", "unknown")));
        // a request that is wrong in every other way still only hears "no": nothing about names or addresses leaks
        assertThrows(ForbiddenException.class, () -> closed.register(new Registration("x", "1", "nope", "unknown")));
        verify(accounts, never()).findByUsernameKey(any());
        verify(accounts, never()).findByEmail(any());
        verify(accounts, never()).save(any(Account.class));
    }

    @Test
    void aMailedInvitationGivesTheAccountItsAddressAlreadyConfirmed() {
        AccountService closed = serviceFor("strict", "closed");
        savingAssignsId(5);
        Invitation mailed = new Invitation(1, 1, "maya@example.test", "hash", 999_000L, 2_000_000L);
        when(invitations.usable("good")).thenReturn(Optional.of(mailed));

        // the address may be left out: the invitation names it
        assertEquals(new AccountResponse(5, "Maya", "secret12"), closed.register(new Registration("Maya", "secret12", null, "good")));

        ArgumentCaptor<Account> saved = ArgumentCaptor.forClass(Account.class);
        verify(accounts).save(saved.capture());
        assertEquals("maya@example.test", saved.getValue().getEmail());
        assertTrue(saved.getValue().isEmailVerified(), "opening the mailed link proved the inbox");
        assertEquals(Long.valueOf(1_000_000L), saved.getValue().getEmailVerifiedAt());
        verify(emailService, never()).startVerification(any(Account.class));
        verify(invitations).markUsed(mailed, 5);
    }

    @Test
    void aMailedInvitationRefusesAnotherAddress() {
        AccountService closed = serviceFor("strict", "closed");
        savingAssignsId(8);
        when(invitations.usable("good")).thenReturn(Optional.of(new Invitation(1, 1, "maya@example.test", "hash", 1L, 2_000_000L)));

        assertThrows(BadRequestException.class, () -> closed.register(new Registration("Maya", "secret12", "other@example.test", "good")));
        assertDoesNotThrow(() -> closed.register(new Registration("Maya", "secret12", " MAYA@example.test ", "good")),
                "the same address in other capitals is the same address");
    }

    @Test
    void aPassedOnInvitationLinkStillNeedsTheAddressConfirmed() {
        AccountService closed = serviceFor("strict", "closed");
        savingAssignsId(6);
        Invitation link = new Invitation(1, 1, null, "hash", 1L, 2_000_000L);
        when(invitations.usable("link")).thenReturn(Optional.of(link));

        assertThrows(BadRequestException.class, () -> closed.register(new Registration("Ben", "secret12", null, "link")),
                "no address in the invitation: the newcomer gives one, as on an open board");
        closed.register(new Registration("Ben", "secret12", "ben@example.test", "link"));

        ArgumentCaptor<Account> saved = ArgumentCaptor.forClass(Account.class);
        verify(accounts).save(saved.capture());
        assertTrue(saved.getValue().isWaitingForVerification());
        verify(emailService).startVerification(saved.getValue());
        verify(invitations).markUsed(link, 6);
    }

    @Test
    void onAnOpenBoardAnInvitationIsOptionalButMustBeGoodIfGiven() {
        savingAssignsId(7);
        assertThrows(ForbiddenException.class, () -> service.register(new Registration("Ada", "secret12", "ada@example.test", "stale")));
        assertDoesNotThrow(() -> service.register(Registration.of("Ada", "secret12", "ada@example.test")));
    }

    // ---- boards (3.0.0) ----

    /** The board the one membership saved during a registration is for. */
    private int boardJoined() {
        ArgumentCaptor<BoardMember> saved = ArgumentCaptor.forClass(BoardMember.class);
        verify(members).save(saved.capture());
        return saved.getValue().getBoardId();
    }

    @Test
    void withoutAnInvitationANewMemberJoinsBoardOne() {
        savingAssignsId(7);
        service.register(Registration.of("Ada", "secret12", "ada@example.test"));

        assertEquals(1, boardJoined());
    }

    @Test
    void withAnInvitationANewMemberJoinsTheBoardItIsFor() {
        AccountService closed = serviceFor("strict", "closed");
        savingAssignsId(9);
        when(invitations.usable("good")).thenReturn(Optional.of(new Invitation(2, 1, "maya@example.test", "hash", 1L, 2_000_000L)));

        closed.register(new Registration("Maya", "secret12", null, "good"));

        assertEquals(2, boardJoined(), "the invitation is for board 2, so that is the board Maya is on");
    }

    @Test
    void aRefusedRegistrationJoinsNoBoard() {
        when(accounts.findByUsernameKey("ambroise")).thenReturn(Optional.of(existing(1, "ambroise", "x")));

        assertThrows(BadRequestException.class, () -> service.register(registration("ambroise", "another1")));
        verify(members, never()).save(any(BoardMember.class));
    }

    // --- 3.2.0: starting a board at sign-up ---

    @Test
    void startingABoardOnAClosedSiteNeedsOpenSignup() {
        AccountService closed = serviceFor("strict", "closed", "invitation");
        assertThrows(ForbiddenException.class, () -> closed.register(
                Registration.startingBoard("Newcomer", "a-long-pass-phrase-1", "new@example.test", "Our flat")));
        verify(accounts, never()).save(any());
        verify(boardService, never()).create(anyInt(), any());
    }

    @Test
    void withOpenSignupANewcomerStartsTheirOwnBoardAndJoinsNoOther() {
        AccountService open = serviceFor("strict", "closed", "open");
        when(accounts.save(any())).thenAnswer(call -> {
            Account account = call.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(account, "accountId", 42);
            return account;
        });
        open.register(Registration.startingBoard("Newcomer", "a-long-pass-phrase-1", "new@example.test", "  Our flat "));
        verify(boardService).create(42, "Our flat");
        verify(members, never()).save(any()); // not on board 1, nor on any other board
        verify(emailService).startVerification(any()); // the address is still to be confirmed
    }

    @Test
    void anInvitationAndANewBoardCannotGoTogether() {
        AccountService open = serviceFor("strict", "closed", "open");
        assertThrows(BadRequestException.class, () -> open.register(new Registration("Newcomer",
                "a-long-pass-phrase-1", "new@example.test", "some-secret", "Our flat")));
        verify(accounts, never()).save(any());
    }

    @Test
    void aBoardNameThatIsNotAcceptableStoresNothing() {
        AccountService open = serviceFor("strict", "closed", "open");
        assertThrows(BadRequestException.class, () -> open.register(
                Registration.startingBoard("Newcomer", "a-long-pass-phrase-1", "new@example.test", "x\u202Ey")));
        verify(accounts, never()).save(any());
    }

    @Test
    void openSignupWithoutABoardNameStillNeedsAnInvitation() {
        AccountService open = serviceFor("strict", "closed", "open");
        assertThrows(ForbiddenException.class, () -> open.register(
                Registration.of("Newcomer", "a-long-pass-phrase-1", "new@example.test")));
    }
}
