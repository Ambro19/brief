package net.onetechly.brief.service;

import net.onetechly.brief.dto.BoardView;
import net.onetechly.brief.entity.Account;
import net.onetechly.brief.entity.Board;
import net.onetechly.brief.entity.BoardMember;
import net.onetechly.brief.entity.Message;
import net.onetechly.brief.exception.BadRequestException;
import net.onetechly.brief.exception.ForbiddenException;
import net.onetechly.brief.exception.NotFoundException;
import net.onetechly.brief.repository.AccountRepository;
import net.onetechly.brief.repository.BoardMemberRepository;
import net.onetechly.brief.repository.BoardRepository;
import net.onetechly.brief.repository.MessageRepository;
import net.onetechly.brief.security.BoardOwnership;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * Boards as members use them (3.1.0): the list of one's boards, creating one, and leaving one.
 *
 * Creating a board makes the creator its owner and its first member. Nobody else is on it until
 * they are invited (InvitationService) and accept. A member may run at most {@link #MAX_OWNED}
 * boards: there are no plans or prices yet (they come after the pilot), but a limit keeps one
 * account from making thousands.
 *
 * A board always has someone who runs it (independent review of 3.1.0). When its owner leaves it,
 * or deletes their account, it goes to the member who joined it first among those left; with
 * nobody left, the board is deleted with everything on it ({@link #ownerLeaves}). 3.2.0: board 1
 * too; only the operator (BRIEF_OWNER_USERNAME) cannot delete their account.
 */
@Service
public class BoardService {

    /** How many boards one member may run. */
    public static final int MAX_OWNED = 10;
    /** The longest board name, in characters (the column is varchar(60)). */
    public static final int NAME_MAX = 60;

    private final BoardRepository boards;
    private final BoardMemberRepository members;
    private final AccountRepository accounts;
    private final BoardOwnership ownership;
    private final MessageRepository messages;
    private final LongSupplier clockSeconds;

    /** The constructor Spring uses (there are two, so it is named). */
    @Autowired
    public BoardService(BoardRepository boards, BoardMemberRepository members, AccountRepository accounts,
                        BoardOwnership ownership, MessageRepository messages) {
        this(boards, members, accounts, ownership, messages, () -> System.currentTimeMillis() / 1000);
    }

    /** The clock is injectable so tests can fix the time. */
    public BoardService(BoardRepository boards, BoardMemberRepository members, AccountRepository accounts,
                        BoardOwnership ownership, MessageRepository messages, LongSupplier clockSeconds) {
        this.boards = boards;
        this.members = members;
        this.accounts = accounts;
        this.ownership = ownership;
        this.messages = messages;
        this.clockSeconds = clockSeconds;
    }

    /**
     * Open sign-up stops when this many boards were created in the last hour (3.2.0). All new boards
     * count, those members create with POST /boards included: a safety valve for the whole service.
     */
    public static final int SIGNUP_BOARDS_PER_HOUR = 60;

    /**
     * 3.2.0 (independent review): a cap on open sign-up by the number of boards created lately, kept in the
     * database, so that it holds across instances and restarts, whatever happens to the per-address
     * counts in memory. 429 when the last hour has seen as many new boards as the cap.
     */
    public void requireSignupCapacity() {
        long hourAgo = clockSeconds.getAsLong() - 3600;
        if (boards.countByCreatedAtGreaterThanEqual(hourAgo) >= SIGNUP_BOARDS_PER_HOUR) {
            throw new net.onetechly.brief.exception.TooManyRequestsException(15 * 60);
        }
    }

    /** The boards this member is on, board 1 first, then in the order they were created. */
    public List<BoardView> boardsOf(int accountId) {
        Account account = accounts.findById(accountId).orElseThrow(NotFoundException::new);
        List<BoardView> result = new ArrayList<>();
        for (BoardMember membership : members.findByAccountIdOrderByBoardIdAsc(accountId)) {
            boards.findById(membership.getBoardId()).ifPresent(board -> result.add(viewOf(board, account)));
        }
        return result;
    }

    /** One board, as this member sees it. 404 if they are not on it. */
    public BoardView boardOf(int boardId, int accountId) {
        Account account = accounts.findById(accountId).orElseThrow(NotFoundException::new);
        if (!members.existsByBoardIdAndAccountId(boardId, accountId)) {
            throw new NotFoundException();
        }
        return viewOf(boards.findById(boardId).orElseThrow(NotFoundException::new), account);
    }

    /**
     * Creates a board run by this member, with them as its only member. 400 if the name is empty,
     * too long or holds control characters, or if they already run {@link #MAX_OWNED} boards.
     * {@code @Transactional}: the board and its first membership are stored together or not at all.
     */
    @Transactional
    public BoardView create(int accountId, String name) {
        Account account = accounts.findById(accountId).orElseThrow(NotFoundException::new);
        String clean = cleanName(name);
        if (boards.countByOwnerId(accountId) >= MAX_OWNED) {
            throw new BadRequestException();
        }
        long now = clockSeconds.getAsLong();
        Board saved = boards.save(new Board(clean, accountId, now));
        members.save(new BoardMember(saved.getBoardId(), accountId, now));
        return new BoardView(saved.getBoardId(), saved.getName(), true, 1);
    }

    /**
     * The member leaves this board, and their posts on it are deleted (as deleting the account
     * deletes them everywhere). Returns the boards they are still on.
     *
     *   404  they are not on it
     *   400  it is their only board (an account on no board could do nothing)
     *   403  the operator suspended it (3.2.0, independent review): nothing on it changes, the
     *        members and their posts included, until the suspension is lifted
     *
     * A board they run goes to the member who joined it first, or is deleted if nobody is left.
     */
    @Transactional
    public List<BoardView> leave(int boardId, int accountId) {
        Account account = accounts.findById(accountId).orElseThrow(NotFoundException::new);
        BoardMember membership = members.findByBoardIdAndAccountId(boardId, accountId).orElseThrow(NotFoundException::new);
        if (boards.findById(boardId).map(Board::isSuspended).orElse(false)) {
            throw new ForbiddenException();
        }
        if (members.findByAccountIdOrderByBoardIdAsc(accountId).size() <= 1) {
            throw new BadRequestException();
        }
        // Asked before the membership goes: board 1 may still be run through the setting (3.2.0).
        boolean runsIt = ownership.isOwner(boardId, account);
        List<Message> posts = messages.findByBoardIdAndPostedByOrderByMessageIdAsc(boardId, accountId);
        if (!posts.isEmpty()) {
            messages.deleteAll(posts);
        }
        members.delete(membership);
        Board board = boards.findById(boardId).orElseThrow(NotFoundException::new);
        if (runsIt) {
            ownerLeaves(board, accountId);
        }
        return boardsOf(accountId);
    }

    /**
     * A board whose owner is going (leaving it, or deleting their account): handed to the member
     * who joined it first among the others, or deleted, with everything on it, if there are none.
     * Runs in the caller's transaction.
     */
    public void ownerLeaves(Board board, int ownerId) {
        Optional<BoardMember> next =
                members.findFirstByBoardIdAndAccountIdNotOrderByJoinedAtAscMemberIdAsc(board.getBoardId(), ownerId);
        if (next.isPresent()) {
            board.setOwnerId(next.get().getAccountId());
            boards.save(board);
        } else if (board.getBoardId() == Board.FIRST) {
            // Board 1 is never deleted: visitors of an open board read it, and newcomers there join it.
            // With nobody left it goes back to the setting BRIEF_OWNER_USERNAME (BoardOwnership).
            board.setOwnerId(null);
            boards.save(board);
        } else {
            boards.delete(board); // the database takes its members, posts and invitations with it (V8)
        }
    }

    /**
     * A board name as stored: trimmed, inner runs of spaces made one, 1 to {@link #NAME_MAX}
     * characters. No control characters (a line break would break the layout) and none of the
     * invisible characters that change the direction of the text after them ("refund\u202Egnp.exe"
     * shows as "refundexe.png"): a name is shown to people it was not written by (independent
     * review of 3.1.0). The joiner inside emoji such as a family is allowed. 400 otherwise.
     */
    static String cleanName(String name) {
        if (name == null) {
            throw new BadRequestException();
        }
        String clean = name.strip().replaceAll("\\s+", " ");
        if (clean.isEmpty() || clean.codePointCount(0, clean.length()) > NAME_MAX
                || clean.length() > NAME_MAX * 2 || clean.codePoints().anyMatch(BoardService::invisibleOrControl)) {
            throw new BadRequestException();
        }
        return clean;
    }

    private static boolean invisibleOrControl(int codePoint) {
        return Character.isISOControl(codePoint) || isBidiControl(codePoint);
    }

    /** The Unicode characters that change the direction of text: embeddings, overrides, isolates, marks. */
    private static boolean isBidiControl(int codePoint) {
        return (codePoint >= 0x202A && codePoint <= 0x202E) || (codePoint >= 0x2066 && codePoint <= 0x2069)
                || codePoint == 0x200E || codePoint == 0x200F || codePoint == 0x061C;
    }

    private BoardView viewOf(Board board, Account account) {
        return new BoardView(board.getBoardId(), board.getName(), ownership.isOwner(board.getBoardId(), account),
                (int) members.countByBoardId(board.getBoardId()), board.isSuspended());
    }
}
