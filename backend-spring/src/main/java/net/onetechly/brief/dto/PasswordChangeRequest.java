package net.onetechly.brief.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The body of POST /password/change (2.9): the current password, and the new one. */
public record PasswordChangeRequest(
        @JsonProperty("current_password") @NotNull @Size(max = 1000) String currentPassword,
        @JsonProperty("new_password") @NotNull @Size(min = 4, max = 1000) String newPassword) {
}
