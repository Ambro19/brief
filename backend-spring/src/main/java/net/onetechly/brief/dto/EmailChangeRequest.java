package net.onetechly.brief.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The body of POST /email/change (2.9): the new address, and the password, asked again. */
public record EmailChangeRequest(
        @NotBlank @Size(max = 254) String email,
        @NotNull @Size(max = 1000) String password) {
}
