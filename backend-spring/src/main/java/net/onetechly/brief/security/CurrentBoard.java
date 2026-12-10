package net.onetechly.brief.security;

import net.onetechly.brief.entity.Board;
import net.onetechly.brief.entity.BoardMember;
import net.onetechly.brief.exception.ForbiddenException;
import net.onetechly.brief.repository.BoardMemberRepository;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Which board the current request is about (3.0.0).
 *
 *   signed in:      the caller's board. In 3.0.0 every account is a member of exactly one board,
 *                   so this is that one. (3.1.0, where one account can be on several, adds a way
 *                   for the web app to say which of them it means.)
 *   not signed in:  board 1, the board that existed before boards. That is what an open board
 *                   shows to visitors, and what compat mode, the original training contract
 *                   without tokens, works on. A closed board refuses visitors before this runs
 *                   (SecurityConfig).
 *
 * A signed-in account that is on no board is refused (403). Migration V8 put every account on
 * board 1 and every new account joins one, so it should not happen; if it ever does, showing
 * board 1 to someone who is not on it would be the worst answer.
 *
 * The controllers ask this once per request and pass the board id to the services, which name it
 * in every query they make. The services never decide the board themselves: that keeps the rule
 * in one place, and makes each service testable with any board id.
 */
@Component
public class CurrentBoard {

    private final AuthGuard authGuard;
    private final BoardMemberRepository members;

    public CurrentBoard(AuthGuard authGuard, BoardMemberRepository members) {
        this.authGuard = authGuard;
        this.members = members;
    }

    /** The id of the board this request reads from and writes to. */
    public int id() {
        Integer callerId = authGuard.currentAccountId();
        if (callerId == null) {
            return Board.FIRST;
        }
        return boardOf(callerId);
    }

    /** The board an account is on: its first, by board id. 403 if it is on none. */
    public int boardOf(int accountId) {
        List<BoardMember> memberships = members.findByAccountIdOrderByBoardIdAsc(accountId);
        if (memberships.isEmpty()) {
            throw new ForbiddenException();
        }
        return memberships.get(0).getBoardId();
    }
}
