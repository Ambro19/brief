package net.onetechly.brief.security;

import jakarta.servlet.http.HttpServletRequest;
import net.onetechly.brief.entity.Board;
import net.onetechly.brief.entity.BoardMember;
import net.onetechly.brief.exception.BadRequestException;
import net.onetechly.brief.exception.ForbiddenException;
import net.onetechly.brief.repository.BoardMemberRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

/**
 * Which board the current request is about (3.0.0; choosing one, 3.1.0).
 *
 *   signed in, with the header X-Brief-Board: that board, if the caller is a member of it;
 *                   403 if not. The web app sends the header with every request once a member
 *                   has chosen a board (3.1.0), so a post can never land on another board than
 *                   the one on screen.
 *   signed in, no header: the caller's first board, by board id. That is what 3.0.0 did, and
 *                   what a client that knows nothing of boards gets.
 *   not signed in:  board 1, the board that existed before boards; the header is ignored. That is
 *                   what an open board shows to visitors, and what compat mode, the original
 *                   training contract without tokens, works on. A closed board refuses visitors
 *                   before this runs (SecurityConfig).
 *
 * A header that is not a number is a 400. A signed-in account that is on no board is refused
 * (403): showing board 1 to someone who is not on it would be the worst answer.
 *
 * The controllers ask this once per request and pass the board id to the services, which name it
 * in every query they make. The services never decide the board themselves: that keeps the rule
 * in one place, and makes each service testable with any board id.
 */
@Component
public class CurrentBoard {

    /** The request header that chooses a board (3.1.0). */
    public static final String HEADER = "X-Brief-Board";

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
        Integer chosen = chosenBoard();
        if (chosen != null) {
            if (!members.existsByBoardIdAndAccountId(chosen, callerId)) {
                throw new ForbiddenException();
            }
            return chosen;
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

    /** The board named by the header of the current request, or null if there is none. 400 if it is not a number. */
    private static Integer chosenBoard() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servlet)) {
            return null; // not in a web request (a test calling a controller directly)
        }
        HttpServletRequest request = servlet.getRequest();
        String value = request.getHeader(HEADER);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            int id = Integer.parseInt(value.trim());
            if (id < 1) {
                throw new BadRequestException();
            }
            return id;
        } catch (NumberFormatException e) {
            throw new BadRequestException();
        }
    }
}
