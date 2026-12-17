package net.onetechly.brief.security;

import net.onetechly.brief.entity.Account;
import net.onetechly.brief.entity.Board;
import net.onetechly.brief.repository.AccountRepository;
import net.onetechly.brief.repository.BoardRepository;
import org.springframework.stereotype.Component;

/**
 * Who runs a board (3.1.0): may invite onto it, see and withdraw its invitations.
 *
 *   every board:      the member stored in its owner_id (V9): whoever created it, or whoever it
 *                     was handed to.
 *   board 1, until    the member named by BRIEF_OWNER_USERNAME (security/BoardOwner), as in 2.5 to
 *   its owner_id      3.1. Board 1 existed before boards had owners; from 3.2.0 the start-up
 *   is filled:        writes that member into its owner_id (FirstBoardOwner), and from then on
 *                     board 1 is an ordinary board: its owner can hand it over by leaving it.
 *                     The setting then names the operator of the service, not an owner.
 *
 * One place answers the question, so that the invitations, the profile (is_owner) and deleting an
 * account cannot disagree about it.
 */
@Component
public class BoardOwnership {

    private final BoardOwner firstBoardOwner;
    private final BoardRepository boards;
    private final AccountRepository accounts;

    public BoardOwnership(BoardOwner firstBoardOwner, BoardRepository boards, AccountRepository accounts) {
        this.firstBoardOwner = firstBoardOwner;
        this.boards = boards;
        this.accounts = accounts;
    }

    /** True if the account with this id runs this board. */
    public boolean isOwner(int boardId, int accountId) {
        return accounts.findById(accountId).map(account -> isOwner(boardId, account)).orElse(false);
    }

    /** True if this account runs this board. False for a board that does not exist. */
    public boolean isOwner(int boardId, Account account) {
        if (account == null) {
            return false;
        }
        return boards.findById(boardId)
                .map(board -> board.getOwnerId() != null
                        ? account.getAccountId().equals(board.getOwnerId())
                        : boardId == Board.FIRST && firstBoardOwner.isOwner(account))
                .orElse(false);
    }
}
