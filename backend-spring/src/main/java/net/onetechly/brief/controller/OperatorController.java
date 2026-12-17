package net.onetechly.brief.controller;

import net.onetechly.brief.dto.OperatorBoard;
import net.onetechly.brief.dto.OperatorSummary;
import net.onetechly.brief.security.AuthGuard;
import net.onetechly.brief.service.OperatorService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The operator page (3.2.0): counts for the whole service, and suspending a board.
 *
 *   GET  /operator/summary                 200 with the counts and one line per board
 *   POST /operator/boards/{id}/suspend     200 with the board's line
 *   POST /operator/boards/{id}/lift        200 with the board's line
 *
 * 401 without a sign-in, 403 for anyone but the operator (BRIEF_OWNER_USERNAME), 404 for a board
 * that does not exist, 400 when the operator tries to suspend a board they run.
 */
@RestController
public class OperatorController {

    private final OperatorService operator;
    private final AuthGuard authGuard;

    public OperatorController(OperatorService operator, AuthGuard authGuard) {
        this.operator = operator;
        this.authGuard = authGuard;
    }

    @GetMapping("/operator/summary")
    public OperatorSummary summary() {
        return operator.summary(authGuard.requireSignedIn());
    }

    @PostMapping("/operator/boards/{boardId}/suspend")
    public OperatorBoard suspend(@PathVariable("boardId") int boardId) {
        return operator.suspend(authGuard.requireSignedIn(), boardId);
    }

    @PostMapping("/operator/boards/{boardId}/lift")
    public OperatorBoard lift(@PathVariable("boardId") int boardId) {
        return operator.lift(authGuard.requireSignedIn(), boardId);
    }
}
