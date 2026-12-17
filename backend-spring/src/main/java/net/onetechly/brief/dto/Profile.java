package net.onetechly.brief.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * What a member may see of their own account: GET /me (2.4). Unlike PublicAccount it includes
 * the email address, so it is only ever sent to the account's owner.
 *
 * can_post is false while an address has been given and not yet confirmed. is_owner (2.5) is
 * true for the member who runs the board and can invite people (see BoardOwner). email_bounced
 * (2.7) is true while mail to the address is known to bounce (see EmailBounces): the web app
 * then asks for a different address in place of "Check your email". pending_email (2.9) is a new
 * address waiting to be confirmed while email stays the confirmed one; pending_email_bounced says
 * that mail to it could not be delivered; pending_email_step says which link the change waits for:
 * "approve" (sent to the current address) or "confirm" (sent to the new one). is_operator (3.2.0)
 * is true for the member named by BRIEF_OWNER_USERNAME, who runs the service as a whole: the web
 * app then shows the operator page. It says nothing about any board.
 */
public record Profile(
        @JsonProperty("account_id") Integer accountId,
        String username,
        String email,
        @JsonProperty("email_verified") boolean emailVerified,
        @JsonProperty("can_post") boolean canPost,
        @JsonProperty("is_owner") boolean isOwner,
        @JsonProperty("email_bounced") boolean emailBounced,
        @JsonProperty("pending_email") String pendingEmail,
        @JsonProperty("pending_email_bounced") boolean pendingEmailBounced,
        @JsonProperty("pending_email_step") String pendingEmailStep,
        @JsonProperty("is_operator") boolean isOperator) {

    /** A profile of someone who is not the operator (the shape of 2.9 to 3.1). */
    public Profile(Integer accountId, String username, String email, boolean emailVerified, boolean canPost,
                   boolean isOwner, boolean emailBounced, String pendingEmail, boolean pendingEmailBounced,
                   String pendingEmailStep) {
        this(accountId, username, email, emailVerified, canPost, isOwner, emailBounced, pendingEmail,
                pendingEmailBounced, pendingEmailStep, false);
    }

    /** A profile with no change of address under way (the shape of 2.4 to 2.8). */
    public Profile(Integer accountId, String username, String email, boolean emailVerified, boolean canPost,
                   boolean isOwner, boolean emailBounced) {
        this(accountId, username, email, emailVerified, canPost, isOwner, emailBounced, null, false, null, false);
    }

    /** The same profile with is_owner answered for another board (3.1.0: the board of the request). */
    public Profile withOwner(boolean owner) {
        return new Profile(accountId, username, email, emailVerified, canPost, owner, emailBounced,
                pendingEmail, pendingEmailBounced, pendingEmailStep, isOperator);
    }
}
