package net.onetechly.brief.service;

import net.onetechly.brief.entity.Account;
import net.onetechly.brief.entity.Message;
import net.onetechly.brief.exception.BadRequestException;
import net.onetechly.brief.exception.ForbiddenException;
import net.onetechly.brief.exception.NotFoundException;
import net.onetechly.brief.entity.Board;
import net.onetechly.brief.repository.AccountRepository;
import net.onetechly.brief.repository.BoardRepository;
import net.onetechly.brief.repository.InvitationRepository;
import net.onetechly.brief.repository.MessageRepository;
import net.onetechly.brief.security.BoardOwner;
import net.onetechly.brief.util.PasswordHasher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Deleting an account (2.5), at its owner's request.
 *
 * What goes, and how:
 *   the account row                    deleted here
 *   its posts                          deleted here, before the account (a post must have an author)
 *   mention rows of those posts,
 *   and rows that mention the member   deleted by the database (on delete cascade, V2)
 *   its emailed links (account_token)  deleted by the database (on delete cascade, V3)
 *   invitations it sent                deleted by the database (on delete cascade, V4)
 *   its board memberships              deleted by the database (on delete cascade, V8)
 *   its posts on every board           deleted here (3.0.0: findByPostedBy is not limited to one board)
 *   boards it runs (3.1.0)             handed to the member who joined each first, or deleted with
 *                                      everything on them when nobody else is on them
 *                                      (BoardService.ownerLeaves; independent review of 3.1.0: a
 *                                      refusal would have kept the account for good)
 *   a bounce report on its address     deleted here (2.7)
 *   invitations it was created with    deleted here: a mailed one holds the member's address
 *                                      (until the review of 2.5.0 the row stayed, with used_by
 *                                      emptied by "on delete set null", and kept the address)
 *   its login tokens                   refused from now on: the filter finds no account
 *
 * Nothing is kept "deactivated": a deleted account is gone, and its name and address are free.
 * Posts by others that mention the member keep their text; the name in them is just a word now.
 */
@Service
public class AccountDeletionService {

    private final AccountRepository accounts;
    private final MessageRepository messages;
    private final InvitationRepository invitations;
    private final EmailBounces bounces;
    private final BoardOwner owner;
    private final BoardRepository boards;
    private final BoardService boardService;

    public AccountDeletionService(AccountRepository accounts, MessageRepository messages,
                                  InvitationRepository invitations, EmailBounces bounces, BoardOwner owner,
                                  BoardRepository boards, BoardService boardService) {
        this.accounts = accounts;
        this.messages = messages;
        this.invitations = invitations;
        this.bounces = bounces;
        this.owner = owner;
        this.boards = boards;
        this.boardService = boardService;
    }

    /**
     * Deletes the account and everything that belongs to it. 404 if there is no such account;
     * 403 if the password is wrong (not 401: the caller IS signed in, and a web app that sees
     * 401 signs its member out); 400 for the owner of board 1, which a setting names.
     *
     * {@code @Transactional}: the posts, the invitation and the account go together or not at all.
     */
    @Transactional
    public void delete(int accountId, String password) {
        Account account = accounts.findById(accountId).orElseThrow(NotFoundException::new);
        if (!passwordMatches(account, password)) {
            throw new ForbiddenException();
        }
        if (owner.isOwner(account)) {
            throw new BadRequestException(); // a closed board without its owner could never invite anyone again
        }
        List<Message> posts = messages.findByPostedByOrderByMessageIdAsc(accountId);
        if (!posts.isEmpty()) {
            messages.deleteAll(posts);
        }
        // 3.1.0: every board the member runs gets a new owner, or goes if nobody else is on it.
        for (Board board : boards.findByOwnerId(accountId)) {
            boardService.ownerLeaves(board, accountId);
        }
        invitations.deleteByUsedBy(accountId); // the invitation this member joined with, and the address in it
        if (account.getEmail() != null) {
            bounces.forget(account.getEmail()); // 2.7: a bounce report about the address goes too
        }
        if (account.getPendingEmail() != null) {
            bounces.forget(account.getPendingEmail()); // 2.9: and one about an address the member was changing to
        }
        accounts.delete(account);
    }

    /** True if the password is this account's. Shared with AccountEmailService (2.9: a change of password or address). */
    static boolean passwordMatches(Account account, String password) {
        if (password == null) {
            return false;
        }
        String stored = account.getPassword();
        return PasswordHasher.isHashed(stored)
                ? PasswordHasher.verify(password, stored)
                : PasswordHasher.constantTimeEquals(stored, password); // a row from before hashing existed
    }
}
