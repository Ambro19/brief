package net.onetechly.brief.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A board as its members see it (3.1.0), in GET /boards, POST /boards and POST /invitations/accept.
 *
 * is_owner says whether the caller runs it (may invite onto it). members counts everyone on it,
 * the caller included.
 */
public record BoardView(
        @JsonProperty("board_id") int boardId,
        String name,
        @JsonProperty("is_owner") boolean isOwner,
        int members) {
}
