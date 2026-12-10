package net.onetechly.brief.repository;

import net.onetechly.brief.entity.Account;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Data access for accounts. There is no implementation class: Spring Data writes one at startup.
 *
 * JpaRepository already provides save, findById, existsById, findAll, delete and more.
 * The methods below are "derived queries": Spring reads the method name and builds the SQL.
 * findByUsernameKey becomes  select ... from account where username_key = ?
 */
public interface AccountRepository extends JpaRepository<Account, Integer> {

    /**
     * The account with this name, whatever capitals it was registered with. The argument must
     * be a key as made by {@link Account#keyOf}. The look-up uses the unique index on username_key.
     */
    Optional<Account> findByUsernameKey(String usernameKey);

    /** The account with this email address (2.4). The argument must be in lower case, as it is stored. */
    Optional<Account> findByEmail(String email);

    /**
     * The members of one board, in the order they joined Brief! (3.0.0: GET /accounts lists
     * the caller's board, not everyone who has an account).
     */
    @Query("select a from Account a, BoardMember bm where bm.accountId = a.accountId"
            + " and bm.boardId = :boardId order by a.accountId asc")
    List<Account> findMembersOf(@Param("boardId") Integer boardId);

    /** One account, only if it is a member of this board (3.0.0). */
    @Query("select a from Account a, BoardMember bm where bm.accountId = a.accountId"
            + " and a.accountId = :accountId and bm.boardId = :boardId")
    Optional<Account> findMemberOf(@Param("accountId") Integer accountId, @Param("boardId") Integer boardId);

    /**
     * The members of one board whose username occurs somewhere inside the given text.
     *
     * A method name cannot express "the column is contained in the parameter", so this query is
     * written out with {@code @Query}. The language is JPQL: it looks like SQL but names the Java
     * class (Account) and field (username), not the table and column. locate(a, b) gives the
     * position of a inside b, or 0 if it is not there.
     *
     * Both sides go through lower(), so the comparison ignores letter case, and one engine (the
     * database) decides what "lower case" means for both.
     *
     * This is a first, coarse filter done by the database: "TestUser1" is also found inside
     * "TestUser10". MentionService then applies the exact whole-word rule to these few rows.
     *
     * 3.0.0: only members of the post's board. A name typed on one board never mentions, or
     * alerts, someone who is not on it.
     */
    @Query("select a from Account a, BoardMember bm where bm.accountId = a.accountId and bm.boardId = :boardId"
            + " and locate(lower(a.username), lower(:text)) > 0")
    List<Account> findMembersNamedIn(@Param("text") String text, @Param("boardId") Integer boardId);

    /**
     * 2.9: forgets every pending address whose link has expired, in one statement that touches
     * only these two columns. (Saving a whole Account read earlier would write back its other
     * fields as they were then: a password or an address changed in the meantime would be undone.
     * The independent review of 2.9.0 found that in the first version.)
     */
    @Transactional
    @Modifying
    @Query("update Account a set a.pendingEmail = null, a.pendingEmailUntil = null where a.pendingEmailUntil < :now")
    int clearExpiredPendingEmails(@Param("now") Long now);
}
