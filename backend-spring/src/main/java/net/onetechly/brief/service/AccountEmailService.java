package net.onetechly.brief.service;

import net.onetechly.brief.dto.Profile;
import net.onetechly.brief.entity.Account;
import net.onetechly.brief.entity.AccountToken;
import net.onetechly.brief.exception.BadRequestException;
import net.onetechly.brief.exception.ForbiddenException;
import net.onetechly.brief.exception.NotFoundException;
import net.onetechly.brief.exception.TooManyRequestsException;
import net.onetechly.brief.exception.UndeliverableAddressException;
import net.onetechly.brief.mail.AccountMails;
import net.onetechly.brief.repository.AccountRepository;
import net.onetechly.brief.security.AuthMode;
import net.onetechly.brief.security.BoardOwner;
import net.onetechly.brief.security.EmailPolicy;
import net.onetechly.brief.security.PasswordPolicy;
import net.onetechly.brief.util.PasswordHasher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * Everything that involves a member's email address (2.4): confirming it, and using it to get
 * back into an account whose password was forgotten.
 *
 * Confirming an address:
 *   1. A member gives an address (when creating the account, or later).
 *   2. A link with a one-time secret is mailed to it.
 *   3. Opening the link sends the secret back. Only someone who can read that inbox can do so,
 *      which is the proof that the address is the member's.
 *   Until step 3 the member can read and cannot post (strict mode).
 *
 * A forgotten password:
 *   1. Someone types an address into "Forgot password?".
 *   2. If it is the confirmed address of an account, a link is mailed to it. If not, nothing
 *      happens. Either way the answer is the same, so the form cannot be used to find out
 *      who has an account.
 *   3. Opening the link lets its holder set a new password. Every login token issued before
 *      that moment stops working: whoever knew the old password is signed out.
 *
 * While signed in (2.9):
 *   - Changing the password asks for the current one. Every other device is signed out, as a
 *     reset does, and the confirmed address is told.
 *   - Changing a confirmed address asks for the password, then two links: the current address
 *     approves (a page with Approve and "This wasn't me"), then the new address proves itself.
 *     Until then the new address waits in pending_email and the account keeps the old one. So a
 *     typo never locks anyone out, and a stolen password alone cannot move an account.
 *   - A new password or a new address retires every link mailed before.
 */
@Service
public class AccountEmailService {

    /** At most one mail of a kind per account in this many seconds. */
    public static final long MAIL_INTERVAL_SECONDS = 60;

    private final AccountRepository accounts;
    private final AccountTokens tokens;
    private final AccountMails mails;
    private final PasswordPolicy passwordPolicy;
    private final AuthMode mode;
    private final BoardOwner owner;
    private final EmailBounces bounces;
    private final Sessions sessions;
    private final LongSupplier clockSeconds;

    /** The constructor Spring uses. */
    @Autowired
    public AccountEmailService(AccountRepository accounts, AccountTokens tokens, AccountMails mails,
                               PasswordPolicy passwordPolicy, AuthMode mode, BoardOwner owner, EmailBounces bounces,
                               Sessions sessions) {
        this(accounts, tokens, mails, passwordPolicy, mode, owner, bounces, sessions, () -> System.currentTimeMillis() / 1000);
    }

    /** The clock is injectable so tests can move time forward without sleeping. */
    public AccountEmailService(AccountRepository accounts, AccountTokens tokens, AccountMails mails,
                               PasswordPolicy passwordPolicy, AuthMode mode, BoardOwner owner,
                               EmailBounces bounces, Sessions sessions, LongSupplier clockSeconds) {
        this.accounts = accounts;
        this.tokens = tokens;
        this.mails = mails;
        this.passwordPolicy = passwordPolicy;
        this.mode = mode;
        this.owner = owner;
        this.bounces = bounces;
        this.sessions = sessions;
        this.clockSeconds = clockSeconds;
    }

    /** What the member may see of their own account. Throws NotFoundException (404) if the id does not exist. */
    public Profile profile(int accountId) {
        return profileOf(accounts.findById(accountId).orElseThrow(NotFoundException::new));
    }

    private Profile profileOf(Account account) {
        bounces.purgeOld(); // 2.7: at most once an hour; keeps the 30-day promise of the Privacy notice
        long now = clockSeconds.getAsLong();
        purgeExpiredPending(now);
        // 2.9: a pending address whose link has expired is no longer shown, even before the purge
        // reaches it. Nothing is saved here: reading an account never writes it back (review of 2.9.0).
        Long until = account.getPendingEmailUntil();
        String pending = until != null && until > now ? account.getPendingEmail() : null;
        // Which link the change waits for: "approve" (at the current address) or "confirm" (at the new one).
        String step = pending == null ? null
                : tokens.hasUsable(account.getAccountId(), AccountToken.CHANGE) ? "confirm" : "approve";
        return new Profile(account.getAccountId(), account.getUsername(), account.getEmail(),
                account.isEmailVerified(), mayPost(account), owner.isOwner(account),
                account.getEmail() != null && bounces.isBounced(account.getEmail()),
                pending, pending != null && bounces.isBounced(pending), step,
                owner.isOwner(account)); // 3.2.0: BRIEF_OWNER_USERNAME names the operator
    }

    /** 2.9: when expired pending addresses were last cleared (seconds), so that it happens at most once an hour. */
    private final java.util.concurrent.atomic.AtomicLong lastPendingPurge = new java.util.concurrent.atomic.AtomicLong(Long.MIN_VALUE / 2);

    /** Clears every pending address whose link has expired, at most once an hour (Privacy notice). */
    private void purgeExpiredPending(long now) {
        long last = lastPendingPurge.get();
        if (now - last < 60 * 60 || !lastPendingPurge.compareAndSet(last, now)) {
            return;
        }
        accounts.clearExpiredPendingEmails(now);
        tokens.forgetExpiredAddresses(); // and the addresses in expired links of a change
    }

    /** What a confirmation link did (2.9): see verify. */
    public enum Confirmed {
        /** An account's first address is confirmed (2.4). */
        FIRST,
        /** A new address replaced a confirmed one. */
        CHANGED
    }

    /** In strict mode a member who gave an address must have confirmed it. In compat mode nothing is asked. */
    private boolean mayPost(Account account) {
        return !mode.isStrict() || !account.isWaitingForVerification();
    }

    /**
     * Passes silently if this account may post or edit; throws ForbiddenException (403) while
     * its address is waiting to be confirmed. An id that belongs to no account passes: saying
     * "no such author" is the job of whoever is about to store the post.
     */
    public void requireMayPost(Integer accountId) {
        if (accountId == null || !mode.isStrict()) {
            return; // compat mode asks for nothing, so there is nothing to look up
        }
        Optional<Account> account = accounts.findById(accountId);
        if (account.isPresent() && account.get().isWaitingForVerification()) {
            throw new ForbiddenException();
        }
    }

    /** Makes a confirmation link for the account's address and mails it. The account must have an address. */
    public void startVerification(Account account) {
        String secret = tokens.issue(account.getAccountId(), AccountToken.VERIFY);
        mails.sendVerification(account.getEmail(), account.getUsername(), secret);
    }

    /**
     * Gives the account an address, or replaces one that was never confirmed, and mails the
     * confirmation link. 400 if the text is not an address, if another account has it, or if
     * the account's address is already confirmed: changing a confirmed address is not part of 2.4.
     * 422 (2.7) if mail to that address bounced in the last day: the same typo, entered again.
     */
    @Transactional
    public Profile setEmail(int accountId, String email) {
        Account account = accounts.findById(accountId).orElseThrow(NotFoundException::new);
        String address = EmailPolicy.normalise(email);
        if (address == null || account.isEmailVerified()) {
            throw new BadRequestException();
        }
        Optional<Account> holder = accounts.findByEmail(address);
        if (holder.isPresent() && !holder.get().getAccountId().equals(accountId)) {
            throw new BadRequestException();
        }
        bounces.allowSending(address);
        account.setEmail(address);
        try {
            // saveAndFlush, not save: an UPDATE is normally sent to the database when the transaction
            // ends, which is after this method. Flushing sends it now, so that a refusal by the
            // unique column arrives here, before any mail is sent.
            account = accounts.saveAndFlush(account);
        } catch (DataIntegrityViolationException e) {
            // Another account took the same address at the same instant; the unique column refused this one.
            throw new BadRequestException();
        }
        startVerification(account);
        return profileOf(account);
    }

    /**
     * Mails the confirmation link again. 400 if there is nothing to confirm; 429 with
     * Retry-After if the last one was sent less than a minute ago; 422 (2.7) if mail to the
     * address bounced in the last day: sending again would only bounce again, so the member is
     * asked for another address. After a day one more try is allowed (EmailBounces.allowSending).
     */
    @Transactional
    public void resendVerification(int accountId) {
        Account account = accounts.findById(accountId).orElseThrow(NotFoundException::new);
        if (!account.isWaitingForVerification()) {
            throw new BadRequestException();
        }
        bounces.allowSending(account.getEmail());
        long since = tokens.secondsSinceLastIssue(accountId, AccountToken.VERIFY);
        if (since >= 0 && since < MAIL_INTERVAL_SECONDS) {
            throw new TooManyRequestsException(MAIL_INTERVAL_SECONDS - since);
        }
        startVerification(account);
    }

    /**
     * Uses a confirmation link. Throws BadRequestException (400) if the secret is unknown, was
     * used before, or is too old. Since 2.9 the same "/?verify=" link also finishes a change of a
     * confirmed address (its second step, at the new address); the answer says which it was. The
     * first step, the approval, has its own page and endpoints (approval, approveChange, denyChange).
     */
    @Transactional
    public Confirmed verify(String secret) {
        Optional<AccountToken> first = tokens.redeem(secret, AccountToken.VERIFY);
        if (first.isEmpty()) {
            confirmChange(tokens.redeem(secret, AccountToken.CHANGE).orElseThrow(BadRequestException::new));
            return Confirmed.CHANGED;
        }
        AccountToken token = first.get();
        Account account = accounts.findById(token.getAccountId()).orElseThrow(BadRequestException::new);
        if (account.getEmail() == null) {
            throw new BadRequestException();
        }
        account.setEmailVerifiedAt(clockSeconds.getAsLong());
        accounts.save(account);
        bounces.forget(account.getEmail()); // the link was opened, so the mail did arrive after all
        return Confirmed.FIRST;
    }

    /** What the approval page shows (2.9): whose account, and the address it would move to. */
    public record Approval(String username, String currentEmail, String newEmail) {
    }

    /**
     * 2.9: looks an approval link up without using it, for the page that asks "Approve, or this
     * wasn't me?". 400 if the link is not good (any more), or its change was cancelled or replaced.
     */
    @Transactional(readOnly = true)
    public Approval approval(String secret) {
        AccountToken token = tokens.find(secret, AccountToken.APPROVE).orElseThrow(BadRequestException::new);
        Account account = accounts.findById(token.getAccountId()).orElseThrow(BadRequestException::new);
        return new Approval(account.getUsername(), account.getEmail(), pendingFor(account, token));
    }

    /**
     * 2.9, step 1: the current address pressed Approve. The new address now gets the link that
     * finishes the change, valid for 24 hours from now. 400 if the link is not good, the change was
     * cancelled or replaced meanwhile (the link is about another address than the one pending), or
     * another account has the new address by now.
     */
    @Transactional
    public void approveChange(String secret) {
        AccountToken token = tokens.redeem(secret, AccountToken.APPROVE).orElseThrow(BadRequestException::new);
        Account account = accounts.findById(token.getAccountId()).orElseThrow(BadRequestException::new);
        String address = pendingFor(account, token);
        account.setPendingEmail(address, clockSeconds.getAsLong() + AccountTokens.VERIFY_SECONDS);
        accounts.save(account);
        String link = tokens.issue(account.getAccountId(), AccountToken.CHANGE, address);
        mails.sendEmailChange(address, account.getUsername(), link);
    }

    /**
     * 2.9: the current address pressed "This wasn't me". The change is dropped and its links stop
     * working; the page then tells the member to change the password. 400 if the link is not good
     * (any more). A link whose change was already replaced still ends the pending one: whoever holds
     * the current inbox has said no.
     */
    @Transactional
    public void denyChange(String secret) {
        AccountToken token = tokens.redeem(secret, AccountToken.APPROVE).orElseThrow(BadRequestException::new);
        Account account = accounts.findById(token.getAccountId()).orElseThrow(BadRequestException::new);
        if (account.getPendingEmail() != null) {
            account.setPendingEmail(null, null);
            accounts.save(account);
        }
        tokens.retire(account.getAccountId(), AccountToken.APPROVE, AccountToken.CHANGE);
        tokens.forgetAddresses(account.getAccountId());
    }

    /**
     * 2.9, step 2: the link sent to the new address was opened. The new address replaces the old
     * one and is confirmed at once (opening the link is the proof); the old address is told. 400 as
     * for approveChange; the link is then not used up (the transaction is rolled back), but there is
     * nothing left for it to do.
     */
    private void confirmChange(AccountToken token) {
        Account account = accounts.findById(token.getAccountId()).orElseThrow(BadRequestException::new);
        String address = pendingFor(account, token);
        String old = account.getEmail();
        account.setEmail(address); // also clears email_verified_at...
        account.setEmailVerifiedAt(clockSeconds.getAsLong()); // ...which the link sets again: this address is proven
        account.setPendingEmail(null, null);
        try {
            accounts.saveAndFlush(account); // as in setEmail: a refusal by the unique column arrives here
        } catch (DataIntegrityViolationException e) {
            throw new BadRequestException();
        }
        bounces.forget(address);
        // Every link mailed before stops working, a password link to the old inbox above all (review of 2.9.0).
        tokens.retire(account.getAccountId(), AccountToken.RESET, AccountToken.APPROVE, AccountToken.CHANGE);
        if (old != null && !bounces.isBlocked(old)) {
            mails.sendEmailChanged(old, account.getUsername(), address);
        }
    }

    /**
     * The pending address a change link may act on: the one the link was made for, still pending,
     * and not taken by another account. Otherwise 400.
     */
    private String pendingFor(Account account, AccountToken token) {
        String address = account.getPendingEmail();
        if (address == null || !address.equals(token.getAddress())) {
            // Cancelled, stopped by a new password, or replaced by a newer request. A link acts only on
            // the address it was made for (independent review of 2.9.0: two requests at the same instant
            // could otherwise leave the link of one with the address of the other).
            throw new BadRequestException();
        }
        Optional<Account> holder = accounts.findByEmail(address);
        if (holder.isPresent() && !holder.get().getAccountId().equals(account.getAccountId())) {
            throw new BadRequestException();
        }
        return address;
    }

    /**
     * 2.9: asks for a new address for an account whose address is confirmed. Stores it as
     * pending and mails an approval link to the CURRENT address; the new address gets its own link
     * only once that one is opened (approveChange). So a change needs the password and the current
     * inbox: someone who learned the password cannot move the account to their own address
     * (independent review of 2.9.0). A member who can no longer read the current address writes to
     * support. Returns the profile, with pending_email set.
     *
     * 400 if the account's address is not confirmed (setEmail replaces an unconfirmed one), if
     * the text is not an address, is the current address, or is another account's; 403 if the
     * password is wrong; 422 if mail to the new or the current address bounced in the last day;
     * 429 if a change was asked for less than a minute ago.
     */
    @Transactional
    public Profile requestEmailChange(int accountId, String email, String password) {
        Account account = accounts.findById(accountId).orElseThrow(NotFoundException::new);
        // The password comes first: every other refusal then says the password was right, which
        // lets the controller stop counting it as a wrong attempt (see AccountEmailController).
        if (!AccountDeletionService.passwordMatches(account, password)) {
            throw new ForbiddenException();
        }
        if (!account.isEmailVerified()) {
            throw new BadRequestException();
        }
        // One request a minute, counted before the address is looked at: otherwise the answers
        // (taken: 400, free: 429) would tell taken addresses from free ones without limit (review of 2.9.0).
        long since = tokens.secondsSinceLastIssue(accountId, AccountToken.APPROVE);
        if (since >= 0 && since < MAIL_INTERVAL_SECONDS) {
            throw new TooManyRequestsException(MAIL_INTERVAL_SECONDS - since);
        }
        String address = EmailPolicy.normalise(email);
        if (address == null || address.equals(account.getEmail())) {
            throw new BadRequestException();
        }
        Optional<Account> holder = accounts.findByEmail(address);
        if (holder.isPresent()) {
            throw new BadRequestException(); // another account's (this one's own was refused above)
        }
        bounces.allowSending(address);
        if (bounces.isBlocked(account.getEmail())) {
            throw new UndeliverableAddressException(); // the approval could not arrive
        }
        account.setPendingEmail(address, clockSeconds.getAsLong() + AccountTokens.VERIFY_SECONDS);
        account = accounts.save(account);
        // An earlier request's links stop working: its approval (issue replaces it) and, if it was
        // approved, the link at its new address, which could otherwise finish this request without
        // a new approval if the same address is asked for again (review of 2.9.0).
        tokens.retire(accountId, AccountToken.CHANGE);
        String secret = tokens.issue(accountId, AccountToken.APPROVE, address);
        mails.sendEmailChangeApproval(account.getEmail(), account.getUsername(), address, secret);
        return profileOf(account);
    }

    /**
     * 2.9: forgets a change of address that was not confirmed. Its links stay in the table until
     * they expire, without their address, and do nothing any more (pendingFor). (It is not deleted, so cancelling and asking again cannot get round the
     * one-mail-a-minute rule.) Returns the profile; harmless when nothing is pending.
     */
    @Transactional
    public Profile cancelEmailChange(int accountId) {
        Account account = accounts.findById(accountId).orElseThrow(NotFoundException::new);
        if (account.getPendingEmail() != null) {
            account.setPendingEmail(null, null);
            account = accounts.save(account);
        }
        tokens.forgetAddresses(accountId); // Privacy notice: the address goes when the change is cancelled
        return profileOf(account);
    }

    /**
     * 2.9: a new password, chosen while signed in. 403 if the current password is wrong; 400 if
     * the new one does not meet the rule of the current mode. Ends every other session (and every
     * token from before 2.8) by moving the account's token generation on, and tells the confirmed
     * address. Returns the new token generation: the caller gives the session it kept a new token.
     */
    @Transactional
    public int changePassword(int accountId, int keepSessionId, String currentPassword, String newPassword) {
        Account account = accounts.findById(accountId).orElseThrow(NotFoundException::new);
        if (!AccountDeletionService.passwordMatches(account, currentPassword)) {
            throw new ForbiddenException();
        }
        if (!passwordPolicy.accepts(account.getUsername(), newPassword)) {
            throw new BadRequestException();
        }
        account.setPassword(PasswordHasher.hash(newPassword));
        account.endAllSessions();
        // A change of address waiting for its link is dropped (review of 2.9.0): the notice to the
        // old address says "change your password" for a change that was not yours, so that must stop it.
        account.setPendingEmail(null, null);
        accounts.save(account);
        tokens.retire(accountId, AccountToken.RESET, AccountToken.APPROVE, AccountToken.CHANGE); // links mailed before
        tokens.forgetAddresses(accountId);
        sessions.endOthers(accountId, keepSessionId);
        if (account.isEmailVerified() && !bounces.isBlocked(account.getEmail())) {
            mails.sendPasswordChanged(account.getEmail(), account.getUsername());
        }
        return account.getTokenVersion();
    }

    /**
     * "Forgot password?": mails a link if, and only if, the text is the confirmed address of
     * an account. Returns normally in every case; the caller answers the same way each time.
     *
     * An address that was never confirmed gets no link. Its owner mistyped it, perhaps, and
     * the inbox it names belongs to a stranger, who must not be handed the account.
     */
    @Transactional
    public void requestPasswordReset(String email) {
        String address = EmailPolicy.normalise(email);
        if (address == null) {
            return;
        }
        Optional<Account> found = accounts.findByEmail(address);
        if (found.isEmpty() || !found.get().isEmailVerified() || bounces.isBlocked(address)) {
            return; // refused in the last day: the link would not arrive; the answer stays the same
        }
        Account account = found.get();
        long since = tokens.secondsSinceLastIssue(account.getAccountId(), AccountToken.RESET);
        if (since >= 0 && since < MAIL_INTERVAL_SECONDS) {
            return; // one was sent a moment ago; a second click on the button does not send another
        }
        String secret = tokens.issue(account.getAccountId(), AccountToken.RESET);
        mails.sendPasswordReset(account.getEmail(), account.getUsername(), secret);
    }

    /**
     * Uses a password link: stores the new password and ends every earlier session of the
     * account. 400 if the link is not good, or if the password does not meet the rule of the
     * current mode. A refused password does not use the link up: the member can try another.
     */
    @Transactional
    public void resetPassword(String secret, String newPassword) {
        // Look first, use afterwards: the password rule needs the username, and a password that
        // is refused must leave the link usable.
        AccountToken token = tokens.find(secret, AccountToken.RESET).orElseThrow(BadRequestException::new);
        Account account = accounts.findById(token.getAccountId()).orElseThrow(BadRequestException::new);
        if (!passwordPolicy.accepts(account.getUsername(), newPassword)) {
            throw new BadRequestException();
        }
        if (tokens.redeem(secret, AccountToken.RESET).isEmpty()) {
            throw new BadRequestException(); // it stopped being good between the two looks: it expired this very second
        }
        account.setPassword(PasswordHasher.hash(newPassword));
        // Every login token issued so far is refused from now on (see JwtAuthenticationFilter).
        account.endAllSessions();
        // 2.9: a change of address asked for by whoever knew the old password is dropped as well:
        // a reset is how a member takes an account back.
        account.setPendingEmail(null, null);
        accounts.save(account);
        tokens.retire(account.getAccountId(), AccountToken.RESET, AccountToken.APPROVE, AccountToken.CHANGE);
        tokens.forgetAddresses(account.getAccountId());
        sessions.endAll(account.getAccountId()); // 2.8: and every session goes, with its push subscription
    }
}
