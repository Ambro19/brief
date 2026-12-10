package net.onetechly.brief.repository;

import net.onetechly.brief.entity.Mention;
import net.onetechly.brief.entity.Message;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Data access for the mention table.
 *
 * A mention row says "message M mentions account A"; the board is the message's. So the queries
 * that answer "who mentioned me?" (3.0.0) join the message and keep only the posts of the board
 * the request is about, and return the posts themselves. The index (account_id, message_id)
 * still finds one member's rows; the message is then read by its primary key.
 */
public interface MentionRepository extends JpaRepository<Mention, Integer> {

    /** Every member one message mentions. */
    List<Mention> findByMessageId(Integer messageId);

    /** The posts on one board that mention one member, oldest first. */
    @Query("select msg from Mention m, Message msg where msg.messageId = m.messageId"
            + " and m.accountId = :accountId and msg.boardId = :boardId order by msg.messageId asc")
    List<Message> findMessagesMentioning(@Param("accountId") Integer accountId, @Param("boardId") Integer boardId);

    // ---- Paging (2.3): newest first, a limited number of rows. Same pattern as MessageRepository. ----

    @Query("select msg from Mention m, Message msg where msg.messageId = m.messageId"
            + " and m.accountId = :accountId and msg.boardId = :boardId order by msg.messageId desc")
    List<Message> findMessagesMentioningNewestFirst(@Param("accountId") Integer accountId,
                                                    @Param("boardId") Integer boardId, Pageable pageable);

    @Query("select msg from Mention m, Message msg where msg.messageId = m.messageId"
            + " and m.accountId = :accountId and msg.boardId = :boardId and msg.messageId < :before"
            + " order by msg.messageId desc")
    List<Message> findMessagesMentioningBefore(@Param("accountId") Integer accountId, @Param("boardId") Integer boardId,
                                               @Param("before") Integer before, Pageable pageable);
}
