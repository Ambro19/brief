package net.onetechly.brief.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A board as its members see it (3.1.0), in GET /boards, POST /boards and POST /invitations/accept.
 *
 * is_owner says whether the caller runs it (may invite onto it). members counts everyone on it,
 * the caller included. suspended (3.2.0): the operator suspended it, and nothing on it can be
 * read or written until that is lifted.
 */
public record BoardView(
        @JsonProperty("board_id") int boardId,
        String name,
        @JsonProperty("is_owner") boolean isOwner,
        int members,
        boolean suspended) {

    /** A board that is not suspended. */
    public BoardView(int boardId, String name, boolean isOwner, int members) {
        this(boardId, name, isOwner, members, false);
    }
}
