package net.onetechly.brief.repository;

import net.onetechly.brief.entity.BoardMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Data access for board memberships (3.0.0). All derived queries but one, written out in SQL. */
public interface BoardMemberRepository extends JpaRepository<BoardMember, Integer> {

    /** True if this account is a member of this board. Uses the unique index (board_id, account_id). */
    boolean existsByBoardIdAndAccountId(Integer boardId, Integer accountId);

    /** The boards one account is on, lowest board id first. Uses the index (account_id, board_id). */
    List<BoardMember> findByAccountIdOrderByBoardIdAsc(Integer accountId);

    /** How many members a board has: for the start-up log. */
    long countByBoardId(Integer boardId);

    /**
     * Puts every account that is on no board onto board 1, in one statement, and returns how many
     * it moved. For BoardMembershipRepair only (see there): in 3.0.0 every account belongs on
     * board 1, and the only way to be on none is to have been created by 2.9.2 during the deploy.
     * Plain SQL, because JPQL cannot insert from a select with a constant in it. The cast tells H2
     * the type of the parameter, which it cannot work out inside a select list.
     */
    @Transactional
    @Modifying
    @Query(value = "insert into board_member (board_id, account_id, joined_at)"
            + " select 1, a.account_id, cast(:now as bigint) from account a"
            + " where not exists (select 1 from board_member bm where bm.account_id = a.account_id)",
            nativeQuery = true)
    int addAccountsOnNoBoardToBoardOne(@Param("now") long now);
}
