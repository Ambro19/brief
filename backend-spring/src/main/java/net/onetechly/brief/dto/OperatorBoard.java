package net.onetechly.brief.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One board as the operator sees it on GET /operator/summary (3.2.0): counts only. The operator
 * runs the service, not the boards on it, so the page shows how big and how busy each board is
 * and who runs it, but never what anyone wrote or who else is on it.
 *
 * owner is the username of whoever runs the board (null if nobody does: board 1 with no setting).
 * created_at and suspended_at are seconds since 1970; suspended_at is null while it is not suspended.
 */
public record OperatorBoard(
        @JsonProperty("board_id") int boardId,
        String name,
        String owner,
        int members,
        long posts,
        @JsonProperty("posts_7_days") long postsSevenDays,
        @JsonProperty("created_at") long createdAt,
        @JsonProperty("suspended_at") Long suspendedAt) {
}
