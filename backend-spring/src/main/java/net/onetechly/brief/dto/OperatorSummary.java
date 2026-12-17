package net.onetechly.brief.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * GET /operator/summary (3.2.0): the service at a glance, for the operator only.
 *
 * accounts counts every account, boards every board, posts every post; posts_7_days the posts of
 * the last seven days. boards_list has one line per board, newest board first.
 */
public record OperatorSummary(
        long accounts,
        long boards,
        @JsonProperty("suspended_boards") long suspendedBoards,
        long posts,
        @JsonProperty("posts_7_days") long postsSevenDays,
        @JsonProperty("boards_list") List<OperatorBoard> boardsList) {
}
