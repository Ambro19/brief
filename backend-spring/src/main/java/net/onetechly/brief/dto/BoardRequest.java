package net.onetechly.brief.dto;

import jakarta.validation.constraints.NotNull;

/** POST /boards (3.1.0): {"name": ...}. The length and the characters are checked by BoardService. */
public record BoardRequest(@NotNull String name) {
}
