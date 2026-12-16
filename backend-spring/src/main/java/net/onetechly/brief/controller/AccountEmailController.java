package net.onetechly.brief.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import net.onetechly.brief.dto.EmailChangeRequest;
import net.onetechly.brief.dto.EmailRequest;
import net.onetechly.brief.dto.PasswordChangeRequest;
import net.onetechly.brief.dto.PasswordResetRequest;
import net.onetechly.brief.dto.Profile;
import net.onetechly.brief.dto.TokenRequest;
import net.onetechly.brief.entity.AccountSession;
import net.onetechly.brief.exception.BadRequestException;
import net.onetechly.brief.exception.ConflictException;
import net.onetechly.brief.exception.ForbiddenException;
import net.onetechly.brief.exception.UnauthorizedException;
import net.onetechly.brief.security.AuthGuard;
import net.onetechly.brief.security.BoardOwnership;
import net.onetechly.brief.security.ClientAddress;
import net.onetechly.brief.security.CurrentBoard;
import net.onetechly.brief.security.JwtService;
import net.onetechly.brief.security.LoginRateLimiter;
import net.onetechly.brief.service.AccountEmailService;
import net.onetechly.brief.service.Sessions;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP endpoints for a member's own account and its email address (2.4).
 *
 * Two of them are called by someone who is NOT signed in, and cannot be: a member who forgot
 * the password, and a member who opens an emailed link on another device. Their proof is the
 * secret in the link, not a login token.
 */
@RestController
public class AccountEmailController {

    private final AccountEmailService emailService;
    private final AuthGuard authGuard;
    private final LoginRateLimiter rateLimiter;
    private final ClientAddress clientAddress;
    private final Sessions sessions;
    private final JwtService jwtService;
    private final CurrentBoard currentBoard;
    private final BoardOwnership ownership;

    public AccountEmailController(AccountEmailService emailService, AuthGuard authGuard,
                                  LoginRateLimiter rateLimiter, ClientAddress clientAddress,
                                  Sessions sessions, JwtService jwtService, CurrentBoard currentBoard,
                                  BoardOwnership ownership) {
        this.emailService = emailService;
        this.authGuard = authGuard;
        this.rateLimiter = rateLimiter;
        this.clientAddress = clientAddress;
        this.sessions = sessions;
        this.jwtService = jwtService;
        this.currentBoard = currentBoard;
        this.ownership = ownership;
    }

    /**
     * 3.1.0: is_owner says whether the member runs the board of this request (the one on screen),
     * not board 1. A request that names no usable board answers false: a profile is still worth
     * showing, and the board list (GET /boards) is where the web app learns about its boards.
     */
    private Profile forBoard(Profile profile) {
        boolean owner;
        try {
            owner = ownership.isOwner(currentBoard.id(), profile.accountId());
        } catch (ForbiddenException | BadRequestException e) {
            owner = false;
        }
        return profile.withOwner(owner);
    }

    /** GET /me - 200 with the caller's own account, including the email address; 401 without a valid token. */
    @GetMapping("/me")
    public Profile me() {
        return forBoard(emailService.profile(signedInAccount()));
    }

    /**
     * POST /accounts/{accountId}/email - gives the account an address, or replaces one that was
     * never confirmed, and mails the confirmation link. 200 with the account; 401 without a
     * token, 403 for someone else's account, 400 if the address is not acceptable.
     */
    @PostMapping("/accounts/{accountId}/email")
    public Profile setEmail(@PathVariable("accountId") int accountId, @Valid @RequestBody EmailRequest request) {
        authGuard.requireSelf(accountId);
        return forBoard(emailService.setEmail(accountId, request.email()));
    }

    /**
     * POST /email/verification - mails the confirmation link again. 200; 401 without a token,
     * 400 if there is nothing to confirm, 429 if the last one was sent less than a minute ago.
     */
    @PostMapping("/email/verification")
    public ResponseEntity<Void> resendVerification() {
        emailService.resendVerification(signedInAccount());
        return ResponseEntity.ok().build();
    }

    /**
     * POST /email/verify - uses a confirmation link. 200, or 400 if the link is not good (any more).
     * Since 2.9 the answer is {"email_changed": true} when the link confirmed a new address for an
     * account that had one already, so the page can say "your new address", and
     * (The approval link of a change has its own endpoints, below.)
     * (Until 2.8 the body was empty; the web app of 2.8 does not read it.)
     */
    @PostMapping("/email/verify")
    public java.util.Map<String, Boolean> verify(@Valid @RequestBody TokenRequest request) {
        return java.util.Map.of("email_changed", emailService.verify(request.token()) == AccountEmailService.Confirmed.CHANGED);
    }

    /**
     * POST /email/change/approval (2.9) - {"token"}: what an approval link is about, without using
     * it: {"username", "email" (current), "new_email"}, for the page that asks "Approve, or this
     * wasn't me?". 400 if the link is not good (any more). Needs no sign-in: the link is the proof.
     */
    @PostMapping("/email/change/approval")
    public java.util.Map<String, String> approval(@Valid @RequestBody TokenRequest request) {
        AccountEmailService.Approval approval = emailService.approval(request.token());
        return java.util.Map.of("username", approval.username(), "email", approval.currentEmail(),
                "new_email", approval.newEmail());
    }

    /** POST /email/change/approve (2.9) - {"token"}: the Approve button. 200, then a link goes to the new address; 400 if the link is not good. */
    @PostMapping("/email/change/approve")
    public ResponseEntity<Void> approve(@Valid @RequestBody TokenRequest request) {
        emailService.approveChange(request.token());
        return ResponseEntity.ok().build();
    }

    /** POST /email/change/deny (2.9) - {"token"}: "This wasn't me". 200, and the change is dropped; 400 if the link is not good. */
    @PostMapping("/email/change/deny")
    public ResponseEntity<Void> deny(@Valid @RequestBody TokenRequest request) {
        emailService.denyChange(request.token());
        return ResponseEntity.ok().build();
    }

    /**
     * POST /password/forgot - asks for a password link. Always 200 for a readable request,
     * whether or not the address belongs to an account: the answer must not tell. 429 after
     * too many requests from one address (strict mode).
     */
    @PostMapping("/password/forgot")
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody EmailRequest request, HttpServletRequest http) {
        rateLimiter.acquire(LoginRateLimiter.keyForAction("forgot", clientAddress.of(http)));
        emailService.requestPasswordReset(request.email());
        return ResponseEntity.ok().build();
    }

    /**
     * POST /password/reset - uses a password link to set a new password. 200; 400 if the link
     * is not good (any more) or the password does not meet the rule of the current mode.
     */
    @PostMapping("/password/reset")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody PasswordResetRequest request) {
        emailService.resetPassword(request.token(), request.password());
        return ResponseEntity.ok().build();
    }

    /**
     * POST /email/change (2.9) - {"email", "password"}: a new address for an account whose address
     * is confirmed. An approval link goes to the current address; once it is opened, a link goes
     * to the new one. 200 with the account (pending_email set); 401 without a token; 403 for a wrong
     * password; 400 if the address is not acceptable or the current one is not confirmed; 422 if
     * mail to it bounced in the last day; 429 if asked less than a minute ago, or after five wrong
     * passwords (counted together with sign-ins, as for deleting an account).
     */
    @PostMapping("/email/change")
    public Profile requestEmailChange(@Valid @RequestBody EmailChangeRequest request, HttpServletRequest http) {
        int accountId = signedInAccount();
        String attemptKey = LoginRateLimiter.keyFor(clientAddress.of(http), emailService.profile(accountId).username());
        return forBoard(withPasswordAttempt(attemptKey, () -> emailService.requestEmailChange(accountId, request.email(), request.password())));
    }

    /** POST /email/change/cancel (2.9) - forgets a change of address not yet confirmed. 200 with the account; 401 without a token. */
    @PostMapping("/email/change/cancel")
    public Profile cancelEmailChange() {
        return forBoard(emailService.cancelEmailChange(signedInAccount()));
    }

    /**
     * POST /password/change (2.9) - {"current_password", "new_password"}. 200 with a new token in
     * X-Auth-Token for this device; every other device is signed out. 401 without a token; 409 for
     * a token from 2.7 or earlier (sign in again first: such a token names no session to keep);
     * 403 for a wrong current password; 400 if the new one does not meet the rule; 429 after five
     * wrong passwords, counted together with sign-ins.
     */
    @PostMapping("/password/change")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody PasswordChangeRequest request, HttpServletRequest http) {
        int accountId = authGuard.requireSignedIn();
        Integer current = authGuard.currentSessionId();
        if (current == null) {
            throw new ConflictException();
        }
        String attemptKey = LoginRateLimiter.keyFor(clientAddress.of(http), emailService.profile(accountId).username());
        int tokenVersion = withPasswordAttempt(attemptKey,
                () -> emailService.changePassword(accountId, current, request.currentPassword(), request.newPassword()));
        AccountSession kept = sessions.list(accountId).stream()
                .filter(session -> session.getSessionId().equals(current))
                .findFirst().orElseThrow(ConflictException::new);
        return ResponseEntity.ok()
                .header(AccountController.TOKEN_HEADER, jwtService.issue(accountId, tokenVersion, current, sessions.tokenExpiry(kept)))
                .build();
    }

    /**
     * Runs an action that checks the password first, counted like a sign-in. Only a wrong password
     * (403) stays counted: any other answer, success or another refusal (a weak new password, a
     * taken address), comes after the password was found right, so the count starts again.
     */
    private <T> T withPasswordAttempt(String attemptKey, java.util.function.Supplier<T> action) {
        rateLimiter.acquire(attemptKey);
        try {
            T result = action.get();
            rateLimiter.recordSuccess(attemptKey);
            return result;
        } catch (ForbiddenException wrongPassword) {
            throw wrongPassword;
        } catch (RuntimeException otherRefusal) {
            rateLimiter.recordSuccess(attemptKey);
            throw otherRefusal;
        }
    }

    private int signedInAccount() {
        Integer accountId = authGuard.currentAccountId();
        if (accountId == null) {
            throw new UnauthorizedException();
        }
        return accountId;
    }
}
