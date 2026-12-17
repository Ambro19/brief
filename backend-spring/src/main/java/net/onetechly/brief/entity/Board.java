package net.onetechly.brief.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One row of the board table (3.0.0): a board that members post on.
 *
 * Until 3.0.0 the whole database was one board. Now every post, membership and invitation names
 * the board it belongs to, and a member of one board cannot read, post to or invite into another.
 * The board that existed before is board 1 ({@link #FIRST}); migration V8 put everyone on it.
 *
 * 3.1.0: members create boards. Each board created then stores its owner (owner_id, V9): the
 * member who created it. Board 1 keeps its owner from the setting BRIEF_OWNER_USERNAME, as in
 * 2.5 to 3.0, so its owner_id is empty. security/BoardOwnership answers "who runs this board?".
 *
 * This table is never sent to clients in 3.0.0, so it has no JSON names.
 */
@Entity
@Table(name = "board")
public class Board {

    /** The board that existed before 3.0.0. Visitors who are not signed in read this one. */
    public static final int FIRST = 1;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "board_id")
    private Integer boardId;

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    /** Seconds since 1970. */
    @Column(name = "created_at", nullable = false)
    private Long createdAt;

    /**
     * The member who runs the board (3.1.0). For board 1 it is filled at start-up from the setting
     * BRIEF_OWNER_USERNAME (3.2.0, FirstBoardOwner); until then that setting names its owner.
     */
    @Column(name = "owner_id")
    private Integer ownerId;

    /** When the operator suspended the board (3.2.0, seconds since 1970); null while it is not suspended. */
    @Column(name = "suspended_at")
    private Long suspendedAt;

    /** JPA needs a no-argument constructor to create objects from query results. */
    protected Board() {
    }

    /** A new board, run by {@code ownerId}. */
    public Board(String name, Integer ownerId, long createdAt) {
        this.name = name;
        this.ownerId = ownerId;
        this.createdAt = createdAt;
    }

    public Integer getBoardId() {
        return boardId;
    }

    public String getName() {
        return name;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public Integer getOwnerId() {
        return ownerId;
    }

    public Long getSuspendedAt() {
        return suspendedAt;
    }

    public boolean isSuspended() {
        return suspendedAt != null;
    }

    /** Suspends the board at this time (seconds since 1970), or lifts the suspension with null (3.2.0). */
    public void setSuspendedAt(Long suspendedAt) {
        this.suspendedAt = suspendedAt;
    }

    /** Hands the board to another member (3.1.0: when its owner leaves it or deletes their account). */
    public void setOwnerId(Integer ownerId) {
        this.ownerId = ownerId;
    }
}
