package net.onetechly.brief.service;

import net.onetechly.brief.entity.Board;
import net.onetechly.brief.repository.AccountRepository;
import net.onetechly.brief.repository.BoardMemberRepository;
import net.onetechly.brief.repository.BoardRepository;
import net.onetechly.brief.security.BoardOwner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Runs once each time the application has started (3.2.0): stores the owner of board 1.
 *
 * Board 1 existed before boards had owners, so from 2.5 to 3.1 the setting BRIEF_OWNER_USERNAME
 * named its owner. From 3.2.0 that setting names the operator of the service, and board 1 is
 * an ordinary board with its owner in owner_id, like every other. This writes the member the
 * setting names into board 1's owner_id, once: if board 1 already has an owner (it was handed
 * over, say), it is left alone.
 *
 * The member must be on board 1. Nothing happens if the setting is empty, names nobody, or
 * names someone who is not on board 1; until then security/BoardOwnership still falls back to
 * the setting for board 1, exactly as in 3.1.
 */
@Component
public class FirstBoardOwner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(FirstBoardOwner.class);

    private final BoardOwner setting;
    private final AccountRepository accounts;
    private final BoardRepository boards;
    private final BoardMemberRepository members;

    public FirstBoardOwner(BoardOwner setting, AccountRepository accounts, BoardRepository boards,
                           BoardMemberRepository members) {
        this.setting = setting;
        this.accounts = accounts;
        this.boards = boards;
        this.members = members;
    }

    // No transaction around the whole run (delta review of 3.2.0): a database error would mark it
    // for rollback, and the commit would then stop the start-up despite the catch below. The one
    // write, claimFirstBoard, runs in its own transaction.
    @Override
    public void run(ApplicationArguments args) {
        try {
            if (!setting.isConfigured()) {
                return;
            }
            Board first = boards.findById(Board.FIRST).orElse(null);
            if (first == null || first.getOwnerId() != null) {
                return;
            }
            accounts.findByUsernameKey(setting.usernameKey())
                    .filter(account -> members.existsByBoardIdAndAccountId(Board.FIRST, account.getAccountId()))
                    .ifPresent(account -> {
                        if (boards.claimFirstBoard(account.getAccountId()) == 0) {
                            return; // handed over meanwhile, by another instance
                        }
                        log.info("Board 1 is now run by {} (stored on the board, no longer read from BRIEF_OWNER_USERNAME).",
                                account.getUsername());
                    });
        } catch (RuntimeException e) {
            log.error("Could not store the owner of board 1. Starting anyway; BRIEF_OWNER_USERNAME still names it.", e);
        }
    }
}
