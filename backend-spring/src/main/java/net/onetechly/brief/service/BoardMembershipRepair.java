package net.onetechly.brief.service;

import net.onetechly.brief.repository.BoardMemberRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Runs once each time the application has started (3.0.0): puts any account that is on no board
 * onto board 1.
 *
 * Why it is needed. Render deploys by starting the new version next to the old one and switching
 * over when the new one answers. Migration V8 runs as 3.0.0 starts, but 2.9.2 keeps serving for
 * those two minutes, and 2.9.2 knows nothing of boards: an account it creates then gets no
 * board_member row. Every request of that member would then be refused (security/CurrentBoard
 * answers 403 for an account on no board), with no way out but SQL (independent review of 3.0.0).
 * This repair finds such accounts at the next start. The deploy note says not to invite anyone
 * while a deploy is running; a restart in the Render dashboard runs the repair again.
 *
 * In 3.0.0 it is always right: there is one board, and every account belongs on it. 3.1.0, where a
 * member can leave a board and be on none, removes this class with the column defaults of V8.
 *
 * If it fails, the application still starts, as MentionBackfill does: an account on no board is
 * better than no application.
 */
@Component
public class BoardMembershipRepair implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BoardMembershipRepair.class);

    private final BoardMemberRepository members;

    public BoardMembershipRepair(BoardMemberRepository members) {
        this.members = members;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int moved = members.addAccountsOnNoBoardToBoardOne(System.currentTimeMillis() / 1000);
            if (moved > 0) {
                log.warn("Boards: {} account(s) were on no board, created by the previous version during the deploy. "
                        + "They are now members of board 1.", moved);
            }
        } catch (RuntimeException e) {
            log.error("Could not check for accounts on no board. Starting anyway.", e);
        }
    }
}
