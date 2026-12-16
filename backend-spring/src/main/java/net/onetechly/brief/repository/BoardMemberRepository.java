package net.onetechly.brief.repository;

import net.onetechly.brief.entity.BoardMember;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Data access for board memberships (3.0.0). Every method is a derived query. */
public interface BoardMemberRepository extends JpaRepository<BoardMember, Integer> {

    /** True if this account is a member of this board. Uses the unique index (board_id, account_id). */
    boolean existsByBoardIdAndAccountId(Integer boardId, Integer accountId);

    /** The boards one account is on, lowest board id first. Uses the index (account_id, board_id). */
    List<BoardMember> findByAccountIdOrderByBoardIdAsc(Integer accountId);

    /** How many members a board has: the start-up log, the list of boards. */
    long countByBoardId(Integer boardId);

    /** One membership (3.1.0: leaving a board). */
    Optional<BoardMember> findByBoardIdAndAccountId(Integer boardId, Integer accountId);

    /**
     * The member of a board who joined it first, leaving one account out (3.1.0): who a board is
     * handed to when its owner leaves. Ties (the same second) go to the earlier row.
     */
    Optional<BoardMember> findFirstByBoardIdAndAccountIdNotOrderByJoinedAtAscMemberIdAsc(Integer boardId, Integer accountId);
}
