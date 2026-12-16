package net.onetechly.brief.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * What the web app may show to someone who opened an invitation link (2.5): who invited them,
 * to which address (null for a link that was passed on), and until when it works.
 */
public record InvitationInfo(
        String inviter,
        String email,
        @JsonProperty("expires_at") long expiresAt,
        /** 3.1.0: the name of the board the invitation is for. */
        String board,
        /** 3.1.0: true if the address it was mailed to already has an account: sign in and join, do not register. */
        @JsonProperty("has_account") boolean hasAccount) {
}
