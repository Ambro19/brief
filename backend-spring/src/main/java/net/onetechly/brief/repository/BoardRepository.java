package net.onetechly.brief.repository;

import net.onetechly.brief.entity.Board;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Data access for boards (3.0.0; owners 3.1.0). Every method is a derived query. */
public interface BoardRepository extends JpaRepository<Board, Integer> {

    /** The boards one member runs. Uses the index on owner_id (V9). */
    List<Board> findByOwnerId(Integer ownerId);

    /** How many boards one member runs: the limit on creating boards. */
    long countByOwnerId(Integer ownerId);

    /** How many boards were created since a time, in seconds (3.2.0: the cap on open sign-up). */
    long countByCreatedAtGreaterThanEqual(Long since);

    /**
     * Stores the owner of board 1 only while it has none (3.2.0, FirstBoardOwner). One statement,
     * so that an instance starting while board 1 is handed over on another cannot overwrite the
     * hand-over (independent review of 3.2.0). Returns 1 if it stored the owner, 0 if not.
     */
    @org.springframework.transaction.annotation.Transactional
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(
            "update Board b set b.ownerId = :ownerId where b.boardId = 1 and b.ownerId is null")
    int claimFirstBoard(@org.springframework.data.repository.query.Param("ownerId") Integer ownerId);

    /** How many boards are suspended (3.2.0: the start-up log). */
    long countBySuspendedAtIsNotNull();
}
