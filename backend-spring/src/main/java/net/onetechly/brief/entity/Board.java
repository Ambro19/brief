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
 * In 3.0.0 there is still only board 1 in production, and nothing a member sees has changed.
 * 3.1.0 lets members create boards; until then the person named by BRIEF_OWNER_USERNAME runs
 * board 1, as before.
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

    /** JPA needs a no-argument constructor to create objects from query results. */
    protected Board() {
    }

    public Board(String name, long createdAt) {
        this.name = name;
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
}
