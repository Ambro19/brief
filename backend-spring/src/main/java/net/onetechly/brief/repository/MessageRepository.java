package net.onetechly.brief.repository;

import net.onetechly.brief.entity.Message;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Data access for messages. Spring Data generates the implementation from the method names:
 * findByBoardIdAndPostedByOrderByMessageIdAsc becomes
 *   select ... from message where board_id = ? and posted_by = ? order by message_id asc
 *
 * 3.0.0: every finder that answers a request names the board. The unscoped finders of 2.x
 * (findAllByOrderByMessageIdDesc and the like) are gone, so no request can read across boards
 * by calling the wrong one. JpaRepository's own findById still exists: the services use
 * {@link #findByMessageIdAndBoardId} instead, and the tests check that a post of another board
 * answers as if it did not exist.
 */
public interface MessageRepository extends JpaRepository<Message, Integer> {

    /** How many posts a board has (3.2.0: the operator page; counts only, never the text). */
    long countByBoardId(Integer boardId);

    /** How many posts a board has had since a time, in seconds (3.2.0: the operator page). */
    long countByBoardIdAndTimePostedEpochGreaterThanEqual(Integer boardId, Long since);

    /** How many posts the whole service has had since a time, in seconds (3.2.0: the operator page). */
    long countByTimePostedEpochGreaterThanEqual(Long since);

    /** One post, only if it is on this board. */
    Optional<Message> findByMessageIdAndBoardId(Integer messageId, Integer boardId);

    /** Every post of a board, oldest first (GET /messages without paging). */
    List<Message> findByBoardIdOrderByMessageIdAsc(Integer boardId);

    /** Every post of one member on a board, oldest first. */
    List<Message> findByBoardIdAndPostedByOrderByMessageIdAsc(Integer boardId, Integer postedBy);

    /**
     * Every post of one member on every board: only for deleting the account (AccountDeletionService),
     * which must remove them all.
     */
    List<Message> findByPostedByOrderByMessageIdAsc(Integer postedBy);

    /** Every post on every board: only for MentionService.rebuildAll, which indexes each post on its own board. */
    List<Message> findAllByOrderByMessageIdAsc();

    // ---- Paging: newest first, a limited number of rows ----
    //
    // A Pageable parameter tells Spring Data how many rows to fetch; it adds the LIMIT to the SQL.
    // "MessageIdLessThan" becomes  where message_id < ?  - the "before" cursor: start below this id.
    // The board ones are answered by the index (board_id, message_id) of V8.

    List<Message> findByBoardIdOrderByMessageIdDesc(Integer boardId, Pageable pageable);

    List<Message> findByBoardIdAndMessageIdLessThanOrderByMessageIdDesc(Integer boardId, Integer messageId, Pageable pageable);

    List<Message> findByBoardIdAndPostedByOrderByMessageIdDesc(Integer boardId, Integer postedBy, Pageable pageable);

    List<Message> findByBoardIdAndPostedByAndMessageIdLessThanOrderByMessageIdDesc(Integer boardId, Integer postedBy,
                                                                                  Integer messageId, Pageable pageable);
}
