package net.onetechly.brief.unit;

import net.onetechly.brief.dto.Profile;
import net.onetechly.brief.entity.Account;
import net.onetechly.brief.entity.AccountSession;
import net.onetechly.brief.entity.AccountToken;
import net.onetechly.brief.entity.EmailBounce;
import net.onetechly.brief.exception.BadRequestException;
import net.onetechly.brief.exception.ForbiddenException;
import net.onetechly.brief.exception.TooManyRequestsException;
import net.onetechly.brief.exception.UndeliverableAddressException;
import net.onetechly.brief.mail.AccountMails;
import net.onetechly.brief.mail.LogMailer;
import net.onetechly.brief.mail.Mail;
import net.onetechly.brief.repository.AccountRepository;
import net.onetechly.brief.repository.AccountSessionRepository;
import net.onetechly.brief.repository.EmailBounceRepository;
import net.onetechly.brief.security.AuthMode;
import net.onetechly.brief.security.BoardOwner;
import net.onetechly.brief.security.PasswordPolicy;
import net.onetechly.brief.service.AccountEmailService;
import net.onetechly.brief.service.AccountEmailService.Confirmed;
import net.onetechly.brief.service.AccountTokens;
import net.onetechly.brief.service.EmailBounces;
import net.onetechly.brief.service.Sessions;
import net.onetechly.brief.util.PasswordHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 2.9 "Ready for a team": changing the password and a confirmed address while signed in, without
 * Spring and without a database. Set up like AccountEmailServiceTest: the service, the links and
 * the texts of the mails are real; the tables, the clock and the post office are played.
 */
class AccountChangesTest {

    private static final String OLD = "ada@example.test";
    private static final String NEW = "ada.new@example.test";

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final InMemoryTokens table = new InMemoryTokens();
    private final LogMailer mailbox = new LogMailer();
    private final EmailBounceRepository bounceTable = mock(EmailBounceRepository.class);
    private final AccountSessionRepository sessionTable = mock(AccountSessionRepository.class);
    private AccountRepository accounts;
    private AccountEmailService service;

    @BeforeEach
    void setUp() {
        accounts = mock(AccountRepository.class);
        when(accounts.save(any(Account.class))).thenAnswer(call -> call.getArgument(0));
        when(accounts.saveAndFlush(any(Account.class))).thenAnswer(call -> call.getArgument(0));
        when(bounceTable.findByAddress(anyString())).thenReturn(Optional.empty());
        AuthMode strict = new AuthMode("strict");
        service = new AccountEmailService(accounts, new AccountTokens(table.repository, now::get),
                new AccountMails(mailbox, "https://brief.example"), new PasswordPolicy(strict), strict, new BoardOwner("Cy"),
                new EmailBounces(bounceTable, now::get), new Sessions(sessionTable, accounts, 12 * 60 * 60, now::get), now::get);
    }

    /** An account with the password "old-secret-1", known to the mocked table by id and address. */
    private Account stored(int id, String username, String email, boolean confirmed) {
        Account account = new Account(username, PasswordHasher.hash("old-secret-1"));
        account.setAccountId(id);
        if (email != null) {
            account.setEmail(email);
            when(accounts.findByEmail(email)).thenReturn(Optional.of(account));
        }
        if (confirmed) {
            account.setEmailVerifiedAt(999_000L);
        }
        when(accounts.findById(id)).thenReturn(Optional.of(account));
        return account;
    }

    /** The secret in the newest mail to this address, after "/?verify=". */
    private String linkMailedTo(String address) {
        return linkMailedTo(address, "verify");
    }

    /** The secret of the newest approval link (2.9: "/?approve=") mailed to this address. */
    private String approvalMailedTo(String address) {
        return linkMailedTo(address, "approve");
    }

    private String linkMailedTo(String address, String kind) {
        Mail mail = mailbox.lastTo(address);
        assertNotNull(mail, "a mail to " + address);
        int start = mail.text().indexOf("/?" + kind + "=");
        assertTrue(start >= 0, "the mail holds a " + kind + " link: " + mail.text());
        int from = start + kind.length() + 3;
        return mail.text().substring(from, mail.text().indexOf('\n', from));
    }

    // ------------------------------------------------------------------ the password

    @Test
    void aWrongCurrentPasswordChangesNothing() {
        Account ada = stored(1, "Ada", OLD, true);
        String before = ada.getPassword();

        assertThrows(ForbiddenException.class, () -> service.changePassword(1, 7, "guess-1234", "new-secret-2"));
        assertThrows(ForbiddenException.class, () -> service.changePassword(1, 7, null, "new-secret-2"));

        assertEquals(before, ada.getPassword());
        assertEquals(0, ada.getTokenVersion(), "nobody was signed out");
        assertTrue(mailbox.recent().isEmpty());
    }

    @Test
    void aNewPasswordMustMeetTheRuleAndTheCurrentOneIsCheckedFirst() {
        Account ada = stored(1, "Ada", OLD, true);
        String before = ada.getPassword();

        assertThrows(BadRequestException.class, () -> service.changePassword(1, 7, "old-secret-1", "short1"), "strict: 8 characters");
        assertThrows(BadRequestException.class, () -> service.changePassword(1, 7, "old-secret-1", "onlyletters"));
        // A weak new password with a wrong current one: the answer is about the current one (403),
        // so that the controller keeps counting it as a wrong attempt.
        assertThrows(ForbiddenException.class, () -> service.changePassword(1, 7, "wrong", "short1"));
        assertEquals(before, ada.getPassword());
    }

    @Test
    void aChangedPasswordSignsOutEveryOtherDeviceAndTellsTheAddress() {
        Account ada = stored(1, "Ada", OLD, true);
        AccountSession here = session(7, 1);
        AccountSession phone = session(8, 1);
        when(sessionTable.findByAccountIdOrderBySessionIdDesc(1)).thenReturn(new ArrayList<>(List.of(phone, here)));

        int generation = service.changePassword(1, 7, "old-secret-1", "new-secret-2");

        assertTrue(PasswordHasher.verify("new-secret-2", ada.getPassword()));
        assertFalse(PasswordHasher.verify("old-secret-1", ada.getPassword()));
        assertEquals(1, generation, "every token issued before is refused from now on");
        assertEquals(1, ada.getTokenVersion());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Iterable<AccountSession>> ended = ArgumentCaptor.forClass(Iterable.class);
        verify(sessionTable).deleteAll(ended.capture());
        assertEquals(List.of(phone), ended.getValue(), "the phone is signed out; this device is kept");

        Mail notice = mailbox.lastTo(OLD);
        assertNotNull(notice);
        assertTrue(notice.subject().contains("password was changed"), notice.subject());
        assertFalse(notice.text().contains("new-secret-2"), "a password is never mailed");
    }

    @Test
    void noNoticeGoesToAnAddressThatWasNeverConfirmed() {
        stored(1, "Ada", OLD, false); // perhaps a typo: the inbox may be a stranger's
        service.changePassword(1, 7, "old-secret-1", "new-secret-2");
        assertNull(mailbox.lastTo(OLD));
    }

    private static AccountSession session(int id, int accountId) {
        AccountSession session = new AccountSession(accountId, true, "Chrome on Windows", 1, 10_000_000);
        try {
            java.lang.reflect.Field field = AccountSession.class.getDeclaredField("sessionId");
            field.setAccessible(true);
            field.set(session, id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return session;
    }

    // ------------------------------------------------------------------ asking for a new address

    /** Asks for NEW, opens the approval link at OLD, and returns the link that then went to NEW. */
    private String approvedChange(int id, String from, String to) {
        service.requestEmailChange(id, to, "old-secret-1");
        service.approveChange(approvalMailedTo(from));
        return linkMailedTo(to);
    }

    @Test
    void aChangeIsFirstApprovedFromTheCurrentAddressAndNothingGoesToTheNewOneBefore() {
        Account ada = stored(1, "Ada", OLD, true);

        Profile profile = service.requestEmailChange(1, "  Ada.New@Example.TEST ", "old-secret-1");

        assertEquals(OLD, ada.getEmail(), "the account keeps its confirmed address");
        assertTrue(ada.isEmailVerified());
        assertEquals(NEW, ada.getPendingEmail());
        assertEquals(NEW, profile.pendingEmail());
        assertEquals("approve", profile.pendingEmailStep());
        assertFalse(profile.pendingEmailBounced());
        assertTrue(profile.canPost(), "a change under way never stops anyone from posting");
        assertNull(mailbox.lastTo(NEW), "a password alone sends nothing to the new address");

        Mail approval = mailbox.lastTo(OLD);
        assertTrue(approval.subject().contains("Approve the change"), approval.subject());
        assertTrue(approval.text().contains(NEW), "the owner sees what they approve: " + approval.text());
        assertTrue(approval.text().contains("https://brief.example/?approve="), approval.text());
    }

    @Test
    void approvingSendsTheLinkToTheNewAddress() {
        Account ada = stored(1, "Ada", OLD, true);
        service.requestEmailChange(1, NEW, "old-secret-1");
        String approval = approvalMailedTo(OLD);
        now.addAndGet(20 * 3_600); // approved late on the first day

        service.approveChange(approval);

        assertEquals(OLD, ada.getEmail(), "still the old one: the new one has not been proven");
        assertEquals("confirm", service.profile(1).pendingEmailStep());
        Mail link = mailbox.lastTo(NEW);
        assertTrue(link.subject().contains("Confirm your new email address"), link.subject());
        assertThrows(BadRequestException.class, () -> service.approveChange(approval), "an approval works once");
        now.addAndGet(20 * 3_600);
        assertEquals(NEW, service.profile(1).pendingEmail(), "the new address gets a full day from the approval");
    }

    @Test
    void theRequestIsRefusedForTheRightReasons() {
        stored(1, "Ada", OLD, true);
        stored(2, "Ben", "ben@example.test", true);
        stored(3, "Cy", "cy@example.test", false);

        assertThrows(ForbiddenException.class, () -> service.requestEmailChange(1, NEW, "wrong"));
        assertThrows(ForbiddenException.class, () -> service.requestEmailChange(3, NEW, "wrong"),
                "the password is checked before anything else");
        assertThrows(BadRequestException.class, () -> service.requestEmailChange(3, NEW, "old-secret-1"),
                "an unconfirmed address is corrected the 2.4 way, not changed");
        assertThrows(BadRequestException.class, () -> service.requestEmailChange(1, "not an address", "old-secret-1"));
        assertThrows(BadRequestException.class, () -> service.requestEmailChange(1, "ADA@example.test", "old-secret-1"), "the same address");
        assertThrows(BadRequestException.class, () -> service.requestEmailChange(1, "ben@example.test", "old-secret-1"), "Ben's");
        assertThrows(BadRequestException.class, () -> service.requestEmailChange(1, "cy@example.test", "old-secret-1"),
                "taken, even unconfirmed");

        when(bounceTable.findByAddress(NEW)).thenReturn(Optional.of(new EmailBounce(NEW, "bounced", "no such mailbox", now.get() - 60)));
        assertThrows(UndeliverableAddressException.class, () -> service.requestEmailChange(1, NEW, "old-secret-1"),
                "the new address bounced in the last day: 422");
        when(bounceTable.findByAddress(NEW)).thenReturn(Optional.empty());
        when(bounceTable.findByAddress(OLD)).thenReturn(Optional.of(new EmailBounce(OLD, "bounced", "mailbox full", now.get() - 60)));
        assertThrows(UndeliverableAddressException.class, () -> service.requestEmailChange(1, NEW, "old-secret-1"),
                "the current address cannot receive the approval: 422");
        assertTrue(mailbox.recent().isEmpty(), "no refusal sends any mail");
    }

    @Test
    void oneRequestAMinuteAndOnlyTheNewestApprovalWorks() {
        Account ada = stored(1, "Ada", OLD, true);
        service.requestEmailChange(1, NEW, "old-secret-1");
        String first = approvalMailedTo(OLD);

        assertThrows(TooManyRequestsException.class, () -> service.requestEmailChange(1, "ada.other@example.test", "old-secret-1"));
        // Cancelling and asking again does not get round the minute: the link stays in the table.
        service.cancelEmailChange(1);
        assertThrows(TooManyRequestsException.class, () -> service.requestEmailChange(1, NEW, "old-secret-1"));

        now.addAndGet(61);
        service.requestEmailChange(1, NEW, "old-secret-1");
        String second = approvalMailedTo(OLD);
        assertNotEquals(first, second);
        assertThrows(BadRequestException.class, () -> service.approveChange(first), "the earlier approval stopped working");
        service.approveChange(second);
        assertEquals(Confirmed.CHANGED, service.verify(linkMailedTo(NEW)));
        assertEquals(NEW, ada.getEmail());
    }

    // ------------------------------------------------------------------ finishing

    @Test
    void openingTheNewAddressLinkMovesTheAccountAndTellsTheOldAddress() {
        Account ada = stored(1, "Ada", OLD, true);
        String secret = approvedChange(1, OLD, NEW);
        now.addAndGet(3_600);

        assertEquals(Confirmed.CHANGED, service.verify(secret), "the answer says a change was confirmed");

        assertEquals(NEW, ada.getEmail());
        assertTrue(ada.isEmailVerified());
        assertEquals(now.get(), ada.getEmailVerifiedAt());
        assertNull(ada.getPendingEmail());
        assertNull(ada.getPendingEmailUntil());
        assertThrows(BadRequestException.class, () -> service.verify(secret), "a link works once");
        Mail done = mailbox.lastTo(OLD);
        assertTrue(done.subject().contains("was changed"), done.subject());
        assertTrue(done.text().contains("a***@example.test") && !done.text().contains(NEW), done.text());
        assertEquals(0, ada.getTokenVersion(), "a change the member approved twice signs nobody out");
    }

    @Test
    void aFirstAddressStillConfirmsAsBefore() {
        Account ben = stored(2, "Ben", "ben@example.test", false);
        service.startVerification(ben);
        assertEquals(Confirmed.FIRST, service.verify(linkMailedTo("ben@example.test")), "not a change: the answer says so");
        assertTrue(ben.isEmailVerified());
    }

    @Test
    void aCancelledChangeCannotBeApprovedOrConfirmedAnyMore() {
        Account ada = stored(1, "Ada", OLD, true);
        service.requestEmailChange(1, NEW, "old-secret-1");
        String approval = approvalMailedTo(OLD);
        Profile profile = service.cancelEmailChange(1);
        assertNull(profile.pendingEmail());
        assertThrows(BadRequestException.class, () -> service.approveChange(approval));
        assertTrue(table.rows.stream().allMatch(t -> t.getAddress() == null), "the address leaves the links too (Privacy notice)");

        now.addAndGet(61);
        String confirm = approvedChange(1, OLD, NEW);
        service.cancelEmailChange(1);
        assertThrows(BadRequestException.class, () -> service.verify(confirm));
        assertEquals(OLD, ada.getEmail());
        assertTrue(ada.isEmailVerified());
        assertDoesNotThrow(() -> service.cancelEmailChange(1), "nothing pending: harmless");
    }

    @Test
    void aLinkActsOnlyOnTheAddressItWasMadeFor() {
        // Review of 2.9.0: two requests at the same instant could leave A's link with B pending.
        Account ada = stored(1, "Ada", OLD, true);
        service.requestEmailChange(1, NEW, "old-secret-1");
        String approval = approvalMailedTo(OLD);
        ada.setPendingEmail("someone.else@example.test", now.get() + 3_600); // what the other request left

        assertThrows(BadRequestException.class, () -> service.approveChange(approval));
        assertNull(mailbox.lastTo("someone.else@example.test"));

        // The same for the second link: made for NEW, it does nothing once something else is pending.
        now.addAndGet(61);
        String link = approvedChange(1, OLD, NEW);
        ada.setPendingEmail("someone.else@example.test", now.get() + 3_600);
        assertThrows(BadRequestException.class, () -> service.verify(link));
        assertEquals(OLD, ada.getEmail());
    }

    @Test
    void anAddressAnotherAccountTookInTheMeantimeIsRefused() {
        Account ada = stored(1, "Ada", OLD, true);
        String secret = approvedChange(1, OLD, NEW);
        stored(2, "Ben", NEW, false); // Ben gave the same address in the meantime

        assertThrows(BadRequestException.class, () -> service.verify(secret));
        assertEquals(OLD, ada.getEmail());

        // And the race the lookup cannot see: the unique column refuses the second at the flush.
        when(accounts.findByEmail(NEW)).thenReturn(Optional.empty());
        when(accounts.saveAndFlush(any(Account.class))).thenThrow(new DataIntegrityViolationException("unique"));
        stored(3, "Cy", "cy@example.test", true);
        String cys = approvedChange(3, "cy@example.test", "cy.new@example.test");
        assertThrows(BadRequestException.class, () -> service.verify(cys));
    }

    @Test
    void aChangeNotFinishedWithin24HoursIsForgotten() {
        stored(1, "Ada", OLD, true);
        service.requestEmailChange(1, NEW, "old-secret-1");
        assertEquals(NEW, service.profile(1).pendingEmail());

        now.addAndGet(AccountTokens.VERIFY_SECONDS + 1);

        assertNull(service.profile(1).pendingEmail(), "the link expired: the address is no longer shown");
        // ...and cleared for every account by one targeted statement, at most once an hour (Privacy notice).
        verify(accounts, org.mockito.Mockito.atLeastOnce()).clearExpiredPendingEmails(now.get());
    }

    @Test
    void readingTheAccountNeverWritesItBack() {
        // Review of 2.9.0: saving an Account read earlier wrote its old fields back over a change
        // made in the meantime (a confirmed address, a new password).
        stored(1, "Ada", OLD, true);
        service.requestEmailChange(1, NEW, "old-secret-1");
        org.mockito.Mockito.clearInvocations(accounts);
        now.addAndGet(AccountTokens.VERIFY_SECONDS + 3 * 3_600);

        service.profile(1);
        service.profile(1);

        org.mockito.Mockito.verify(accounts, org.mockito.Mockito.never()).save(any(Account.class));
        org.mockito.Mockito.verify(accounts, org.mockito.Mockito.never()).saveAndFlush(any(Account.class));
        org.mockito.Mockito.verify(accounts, org.mockito.Mockito.times(1)).clearExpiredPendingEmails(any());
    }

    @Test
    void aNewPasswordStopsAChangeUnderWay() {
        Account ada = stored(1, "Ada", OLD, true);
        String confirm = approvedChange(1, OLD, NEW);

        service.changePassword(1, 7, "old-secret-1", "taken-back-9");

        assertNull(ada.getPendingEmail());
        assertThrows(BadRequestException.class, () -> service.verify(confirm));
        assertEquals(OLD, ada.getEmail());
    }

    @Test
    void aResetOfThePasswordStopsAChangeUnderWay() {
        Account ada = stored(1, "Ada", OLD, true);
        service.requestEmailChange(1, "thief@example.test", "old-secret-1");
        String approval = approvalMailedTo(OLD);

        service.requestPasswordReset(OLD);
        Mail reset = mailbox.lastTo(OLD);
        int from = reset.text().indexOf("/?reset=") + "/?reset=".length();
        service.resetPassword(reset.text().substring(from, reset.text().indexOf('\n', from)), "taken-back-9");

        assertNull(ada.getPendingEmail());
        assertThrows(BadRequestException.class, () -> service.approveChange(approval), "the approval does nothing any more");
        assertEquals(OLD, ada.getEmail());
    }

    @Test
    void theProfileSaysWhenMailToTheNewAddressBounced() {
        stored(1, "Ada", OLD, true);
        approvedChange(1, OLD, NEW);
        when(bounceTable.findByAddress(NEW)).thenReturn(Optional.of(new EmailBounce(NEW, "bounced", "no such mailbox", now.get())));

        Profile profile = service.profile(1);
        assertEquals(NEW, profile.pendingEmail());
        assertTrue(profile.pendingEmailBounced());
        assertFalse(profile.emailBounced(), "the confirmed address is fine");
    }

    @Test
    void theApprovalPageShowsTheChangeWithoutUsingTheLink() {
        stored(1, "Ada", OLD, true);
        service.requestEmailChange(1, NEW, "old-secret-1");
        String approval = approvalMailedTo(OLD);

        AccountEmailService.Approval shown = service.approval(approval);
        assertEquals(new AccountEmailService.Approval("Ada", OLD, NEW), shown);
        assertEquals(shown, service.approval(approval), "looking does not use the link up");
        assertNull(mailbox.lastTo(NEW));
        assertThrows(BadRequestException.class, () -> service.verify(approval), "and /email/verify does not approve");
        assertThrows(BadRequestException.class, () -> service.approval("no-such-link"));
    }

    @Test
    void thisWasntMeDropsTheChange() {
        Account ada = stored(1, "Ada", OLD, true);
        service.requestEmailChange(1, NEW, "old-secret-1");
        String approval = approvalMailedTo(OLD);

        service.denyChange(approval);

        assertNull(ada.getPendingEmail());
        assertNull(service.profile(1).pendingEmail());
        assertThrows(BadRequestException.class, () -> service.approveChange(approval), "the link is used up");
        assertNull(mailbox.lastTo(NEW));
        assertEquals(OLD, ada.getEmail());
    }

    @Test
    void aFinishedChangeRetiresEveryLinkMailedBefore() {
        // Review of 2.9.0: a password link mailed to the old inbox worked for an hour after the change.
        Account ada = stored(1, "Ada", OLD, true);
        service.requestPasswordReset(OLD);
        Mail reset = mailbox.lastTo(OLD);
        int from = reset.text().indexOf("/?reset=") + "/?reset=".length();
        String resetSecret = reset.text().substring(from, reset.text().indexOf('\n', from));
        String confirm = approvedChange(1, OLD, NEW);

        service.verify(confirm);

        assertThrows(BadRequestException.class, () -> service.resetPassword(resetSecret, "stolen-pass-9"));
        assertTrue(PasswordHasher.verify("old-secret-1", ada.getPassword()));
    }

    @Test
    void aNewRequestRetiresTheLinkOfAnEarlierApprovedOne() {
        // Review of 2.9.0: change to A approved, then B, then A again: the first A link finished it
        // without the new approval.
        Account ada = stored(1, "Ada", OLD, true);
        String firstLinkForNew = approvedChange(1, OLD, NEW);
        now.addAndGet(61);
        service.requestEmailChange(1, "b@example.test", "old-secret-1");
        now.addAndGet(61);
        Profile again = service.requestEmailChange(1, NEW, "old-secret-1");

        assertEquals("approve", again.pendingEmailStep(), "waiting at the current address, not the new one");
        assertThrows(BadRequestException.class, () -> service.verify(firstLinkForNew));
        assertEquals(OLD, ada.getEmail());
    }

    @Test
    void theMinuteIsCountedBeforeTheAddressIsLookedAt() {
        // Review of 2.9.0: taken (400) and free (429) addresses could be told apart without limit.
        stored(1, "Ada", OLD, true);
        stored(2, "Ben", "ben@example.test", true);
        service.requestEmailChange(1, NEW, "old-secret-1");
        assertThrows(TooManyRequestsException.class, () -> service.requestEmailChange(1, "ben@example.test", "old-secret-1"));
        assertThrows(TooManyRequestsException.class, () -> service.requestEmailChange(1, "free@example.test", "old-secret-1"));
    }

    @Test
    void theApprovalPageRefusesAChangeThatWasCancelled() {
        stored(1, "Ada", OLD, true);
        service.requestEmailChange(1, NEW, "old-secret-1");
        String approval = approvalMailedTo(OLD);
        service.cancelEmailChange(1);

        assertThrows(BadRequestException.class, () -> service.approval(approval), "the page says the link no longer works");
    }

    @Test
    void aNewPasswordRetiresAPasswordLinkMailedBefore() {
        Account ada = stored(1, "Ada", OLD, true);
        service.requestPasswordReset(OLD);
        Mail reset = mailbox.lastTo(OLD);
        int from = reset.text().indexOf("/?reset=") + "/?reset=".length();
        String resetSecret = reset.text().substring(from, reset.text().indexOf('\n', from));

        service.changePassword(1, 7, "old-secret-1", "taken-back-9");

        assertThrows(BadRequestException.class, () -> service.resetPassword(resetSecret, "stolen-pass-9"));
        assertTrue(PasswordHasher.verify("taken-back-9", ada.getPassword()));
    }

    @Test
    void theAddressesInExpiredLinksAreForgottenToo() {
        stored(1, "Ada", OLD, true);
        service.requestEmailChange(1, NEW, "old-secret-1");
        now.addAndGet(AccountTokens.VERIFY_SECONDS + 1);

        service.profile(1);

        assertTrue(table.rows.stream().allMatch(t -> t.getAddress() == null), "Privacy notice: soon after the links expire");
    }

    @Test
    void theNewPurposesFitTheColumn() {
        assertTrue(AccountToken.CHANGE.length() <= 16 && AccountToken.APPROVE.length() <= 16, "account_token.purpose is 16 characters");
    }
}
