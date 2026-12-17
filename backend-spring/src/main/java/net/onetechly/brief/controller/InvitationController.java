package net.onetechly.brief.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import net.onetechly.brief.dto.EmailRequest;
import net.onetechly.brief.dto.BoardView;
import net.onetechly.brief.dto.InvitationInfo;
import net.onetechly.brief.dto.InvitationLink;
import net.onetechly.brief.dto.InvitationView;
import net.onetechly.brief.dto.TokenRequest;
import net.onetechly.brief.exception.BadRequestException;
import net.onetechly.brief.exception.UnauthorizedException;
import net.onetechly.brief.security.AuthGuard;
import net.onetechly.brief.security.CurrentBoard;
import net.onetechly.brief.service.AccountEmailService;
import net.onetechly.brief.service.BoardService;
import net.onetechly.brief.security.ClientAddress;
import net.onetechly.brief.security.LoginRateLimiter;
import net.onetechly.brief.service.InvitationService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * HTTP endpoints for invitations (2.5).
 *
 * Four are for the board owner and need a login token in every mode. One is for the person
 * who opened an invitation link, who has no account yet and so cannot be signed in: their
 * proof is the secret in the link. And one (3.1.0) is for a member who already has an account:
 * signed in, they join the board of the invitation.
 */
@RestController
public class InvitationController {

    private final InvitationService invitations;
    private final AuthGuard authGuard;
    private final LoginRateLimiter rateLimiter;
    private final ClientAddress clientAddress;
    private final CurrentBoard board;
    private final BoardService boards;
    private final AccountEmailService emailService;

    public InvitationController(InvitationService invitations, AuthGuard authGuard,
                                LoginRateLimiter rateLimiter, ClientAddress clientAddress, CurrentBoard board,
                                BoardService boards, AccountEmailService emailService) {
        this.emailService = emailService;
        this.invitations = invitations;
        this.authGuard = authGuard;
        this.rateLimiter = rateLimiter;
        this.clientAddress = clientAddress;
        this.board = board;
        this.boards = boards;
    }

    /**
     * POST /invitations - mails an invitation to {"email": ...}. 200 with the invitation; 401
     * without a token; 403 for anyone but the board owner; 400 if the text is not an address or
     * the address already has an account; 429 after 50 invitations in a day.
     */
    @PostMapping("/invitations")
    public InvitationView invite(@Valid @RequestBody EmailRequest request) {
        int caller = signedInAccount();
        // 3.2.0: as for posting, an address waiting to be confirmed may not invite (403). Since
        // anyone may start a board, this keeps invitations from coming out of throwaway accounts.
        emailService.requireMayPost(caller);
        return invitations.invite(board.id(), caller, request.email());
    }

    /** POST /invitations/link - an invitation that is not mailed; the answer carries its link, this once. */
    @PostMapping("/invitations/link")
    public InvitationLink createLink() {
        int caller = signedInAccount();
        emailService.requireMayPost(caller); // 3.2.0: same rule as above
        return invitations.createLink(board.id(), caller);
    }

    /** GET /invitations - what the board owner sent, newest first. */
    @GetMapping("/invitations")
    public List<InvitationView> list() {
        int caller = signedInAccount();
        return invitations.list(board.id(), caller);
    }

    /** DELETE /invitations/{id} - withdraws an unused invitation. 404 if it is not the caller's; 400 if it was used. */
    @DeleteMapping("/invitations/{invitationId}")
    public ResponseEntity<Void> withdraw(@PathVariable("invitationId") int invitationId) {
        int caller = signedInAccount();
        invitations.withdraw(board.id(), caller, invitationId);
        return ResponseEntity.ok().build();
    }

    /**
     * POST /invitations/lookup - {"token": the secret from the link}. 200 with who sent it, to
     * which address, and until when; 400 if the link is unknown, used, expired or withdrawn.
     * Needs no sign-in. Counted per address like the other things that can be tried.
     */
    @PostMapping("/invitations/lookup")
    public InvitationInfo lookup(@Valid @RequestBody TokenRequest request, HttpServletRequest http) {
        String key = LoginRateLimiter.keyForAction("invite", clientAddress.of(http));
        rateLimiter.acquire(key);
        InvitationInfo info = invitations.lookup(request.token()).orElseThrow(BadRequestException::new);
        rateLimiter.recordSuccess(key);
        return info;
    }

    /**
     * POST /invitations/accept - {"token": the secret from the link} (3.1.0). The signed-in caller
     * joins the board of the invitation; 200 with that board. 401 without a token; 400 if the link
     * is unknown, used, expired or withdrawn; 403 if it was mailed to another address than the
     * caller's confirmed one. Counted per address like the lookup: a secret cannot be guessed here
     * either.
     */
    @PostMapping("/invitations/accept")
    public BoardView accept(@Valid @RequestBody TokenRequest request, HttpServletRequest http) {
        int caller = signedInAccount();
        String key = LoginRateLimiter.keyForAction("invite", clientAddress.of(http));
        rateLimiter.acquire(key);
        int boardId;
        try {
            boardId = invitations.accept(request.token(), caller);
        } catch (DataIntegrityViolationException e) {
            // Two accepts by the same member at the same moment: the other one put them on the
            // board (unique board_id, account_id). Answer as for a member already on it.
            // The invitation may be used up by now (by that other request), so it is looked up as it is.
            boardId = invitations.boardOfSecret(request.token()).orElseThrow(BadRequestException::new);
        }
        rateLimiter.recordSuccess(key);
        return boards.boardOf(boardId, caller);
    }

    private int signedInAccount() {
        Integer accountId = authGuard.currentAccountId();
        if (accountId == null) {
            throw new UnauthorizedException();
        }
        return accountId;
    }
}
