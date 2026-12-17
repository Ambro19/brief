package net.onetechly.brief.service;

import net.onetechly.brief.dto.OperatorBoard;
import net.onetechly.brief.dto.OperatorSummary;
import net.onetechly.brief.entity.Account;
import net.onetechly.brief.entity.Board;
import net.onetechly.brief.exception.BadRequestException;
import net.onetechly.brief.exception.ForbiddenException;
import net.onetechly.brief.exception.NotFoundException;
import net.onetechly.brief.repository.AccountRepository;
import net.onetechly.brief.repository.BoardMemberRepository;
import net.onetechly.brief.repository.BoardRepository;
import net.onetechly.brief.repository.MessageRepository;
import net.onetechly.brief.security.BoardOwner;
import net.onetechly.brief.security.BoardOwnership;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * The operator page (3.2.0, milestone M4).
 *
 * The operator is whoever runs the service: the member named by BRIEF_OWNER_USERNAME. From 3.2.0
 * anyone may start a board, so the operator needs to see how the service is used and to stop a
 * board that is used for spam or abuse. The operator is not a member of other people's boards
 * and does not read them: this page holds counts, names of boards and who runs them, never posts
 * and never member lists. That is a promise to the people who run boards, and the tests hold it.
 *
 * Suspending a board keeps everything on it, but nobody can read or write there, and its
 * invitations stop working, until the operator lifts the suspension (security/CurrentBoard,
 * InvitationService). The operator cannot suspend a board they run themselves: that would only
 * lock themselves out.
 */
@Service
public class OperatorService {

    private static final long WEEK_SECONDS = 7L * 24 * 60 * 60;

    private final BoardOwner operator;
    private final BoardOwnership ownership;
    private final AccountRepository accounts;
    private final BoardRepository boards;
    private final BoardMemberRepository members;
    private final MessageRepository messages;
    private final LongSupplier clockSeconds;

    @Autowired
    public OperatorService(BoardOwner operator, BoardOwnership ownership, AccountRepository accounts,
                           BoardRepository boards, BoardMemberRepository members, MessageRepository messages) {
        this(operator, ownership, accounts, boards, members, messages, () -> System.currentTimeMillis() / 1000);
    }

    /** The clock is injectable so tests can fix the time. */
    public OperatorService(BoardOwner operator, BoardOwnership ownership, AccountRepository accounts,
                           BoardRepository boards, BoardMemberRepository members, MessageRepository messages,
                           LongSupplier clockSeconds) {
        this.operator = operator;
        this.ownership = ownership;
        this.accounts = accounts;
        this.boards = boards;
        this.members = members;
        this.messages = messages;
        this.clockSeconds = clockSeconds;
    }

    /** True if this account is the operator. */
    public boolean isOperator(int accountId) {
        return accounts.findById(accountId).map(operator::isOwner).orElse(false);
    }

    /** GET /operator/summary. 403 for anyone but the operator. */
    @Transactional(readOnly = true)
    public OperatorSummary summary(int callerId) {
        requireOperator(callerId);
        long weekAgo = clockSeconds.getAsLong() - WEEK_SECONDS;
        List<OperatorBoard> list = new ArrayList<>();
        long suspended = 0;
        for (Board board : boards.findAll(Sort.by(Sort.Direction.DESC, "boardId"))) {
            if (board.isSuspended()) {
                suspended++;
            }
            list.add(new OperatorBoard(board.getBoardId(), board.getName(), ownerName(board),
                    (int) members.countByBoardId(board.getBoardId()),
                    messages.countByBoardId(board.getBoardId()),
                    messages.countByBoardIdAndTimePostedEpochGreaterThanEqual(board.getBoardId(), weekAgo),
                    board.getCreatedAt(), board.getSuspendedAt()));
        }
        return new OperatorSummary(accounts.count(), list.size(), suspended, messages.count(),
                messages.countByTimePostedEpochGreaterThanEqual(weekAgo), list);
    }

    /**
     * POST /operator/boards/{id}/suspend. 403 for anyone but the operator; 404 for a board that does
     * not exist; 400 for a board the operator runs, and for board 1. Suspending a suspended board changes nothing.
     */
    @Transactional
    public OperatorBoard suspend(int callerId, int boardId) {
        Account caller = requireOperator(callerId);
        Board board = boards.findById(boardId).orElseThrow(NotFoundException::new);
        // Not a board the operator runs (that would only lock them out), and not board 1: visitors of
        // an open site read it, and newcomers there join it (independent review of 3.2.0).
        if (ownership.isOwner(boardId, caller) || boardId == Board.FIRST) {
            throw new BadRequestException();
        }
        if (!board.isSuspended()) {
            board.setSuspendedAt(clockSeconds.getAsLong());
            boards.save(board);
        }
        return lineOf(board);
    }

    /** POST /operator/boards/{id}/lift. 403 for anyone but the operator; 404 for a board that does not exist. */
    @Transactional
    public OperatorBoard lift(int callerId, int boardId) {
        requireOperator(callerId);
        Board board = boards.findById(boardId).orElseThrow(NotFoundException::new);
        if (board.isSuspended()) {
            board.setSuspendedAt(null);
            boards.save(board);
        }
        return lineOf(board);
    }

    private OperatorBoard lineOf(Board board) {
        long weekAgo = clockSeconds.getAsLong() - WEEK_SECONDS;
        return new OperatorBoard(board.getBoardId(), board.getName(), ownerName(board),
                (int) members.countByBoardId(board.getBoardId()), messages.countByBoardId(board.getBoardId()),
                messages.countByBoardIdAndTimePostedEpochGreaterThanEqual(board.getBoardId(), weekAgo),
                board.getCreatedAt(), board.getSuspendedAt());
    }

    /** The username of whoever runs the board: owner_id, or for board 1 without one the setting. */
    private String ownerName(Board board) {
        if (board.getOwnerId() != null) {
            return accounts.findById(board.getOwnerId()).map(Account::getUsername).orElse(null);
        }
        if (board.getBoardId() == Board.FIRST && operator.isConfigured()) {
            return accounts.findByUsernameKey(operator.usernameKey()).map(Account::getUsername).orElse(null);
        }
        return null;
    }

    private Account requireOperator(int callerId) {
        return accounts.findById(callerId).filter(operator::isOwner).orElseThrow(ForbiddenException::new);
    }
}
