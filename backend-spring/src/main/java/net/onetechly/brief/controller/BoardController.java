package net.onetechly.brief.controller;

import jakarta.validation.Valid;
import net.onetechly.brief.dto.BoardRequest;
import net.onetechly.brief.dto.BoardView;
import net.onetechly.brief.exception.UnauthorizedException;
import net.onetechly.brief.security.AuthGuard;
import net.onetechly.brief.service.AccountEmailService;
import net.onetechly.brief.service.BoardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * HTTP endpoints for boards (3.1.0). Both need a login token, in every mode and on every board:
 * a list of one's boards is about the caller, and so is creating one.
 *
 *   GET  /boards   200 with the boards the caller is on (board 1 first)
 *   POST /boards/{id}/leave   the caller leaves the board, and their posts on it are deleted; 200
 *                  with the boards they are still on. 404 if they are not on it; 400 if it is
 *                  their only board, or board 1 and they run it. A board they run goes to the
 *                  member who joined it first, or is deleted when nobody is left.
 *   POST /boards   {"name": ...}; 200 with the new board, which the caller runs; 400 for a name
 *                  that is empty, longer than 60 characters or holds control characters, or once
 *                  the caller runs 10 boards; 403 while the caller may not post (address not
 *                  confirmed, strict mode)
 *
 * Choosing which board a request is about is not an endpoint: the web app sends the header
 * X-Brief-Board with every request (see security/CurrentBoard).
 */
@RestController
public class BoardController {

    private final BoardService boards;
    private final AuthGuard authGuard;
    private final AccountEmailService emailService;

    public BoardController(BoardService boards, AuthGuard authGuard, AccountEmailService emailService) {
        this.boards = boards;
        this.authGuard = authGuard;
        this.emailService = emailService;
    }

    @GetMapping("/boards")
    public List<BoardView> list() {
        return boards.boardsOf(signedInAccount());
    }

    @PostMapping("/boards")
    public BoardView create(@Valid @RequestBody BoardRequest request) {
        int caller = signedInAccount();
        emailService.requireMayPost(caller); // making a board is writing: the same rule as for a post
        return boards.create(caller, request.name());
    }

    @PostMapping("/boards/{boardId}/leave")
    public List<BoardView> leave(@PathVariable("boardId") int boardId) {
        return boards.leave(boardId, signedInAccount());
    }

    private int signedInAccount() {
        Integer accountId = authGuard.currentAccountId();
        if (accountId == null) {
            throw new UnauthorizedException();
        }
        return accountId;
    }
}
