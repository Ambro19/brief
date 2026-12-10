package net.onetechly.brief.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One row of the board_member table (3.0.0): "account A is a member of board B".
 *
 * The pair is unique (constraint uq_board_member), and deleting the account deletes its rows
 * (on delete cascade, V8). In 3.0.0 every account is a member of exactly one board; 3.1.0 lets
 * one account be on several.
 *
 * This table is never sent to clients, so it has no JSON names.
 */
@Entity
@Table(name = "board_member")
public class BoardMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_id")
    private Integer memberId;

    @Column(name = "board_id", nullable = false)
    private Integer boardId;

    @Column(name = "account_id", nullable = false)
    private Integer accountId;

    /** Seconds since 1970. */
    @Column(name = "joined_at", nullable = false)
    private Long joinedAt;

    /** JPA needs a no-argument constructor to create objects from query results. */
    protected BoardMember() {
    }

    public BoardMember(int boardId, int accountId, long joinedAt) {
        this.boardId = boardId;
        this.accountId = accountId;
        this.joinedAt = joinedAt;
    }

    public Integer getMemberId() {
        return memberId;
    }

    public Integer getBoardId() {
        return boardId;
    }

    public Integer getAccountId() {
        return accountId;
    }

    public long getJoinedAt() {
        return joinedAt;
    }
}
