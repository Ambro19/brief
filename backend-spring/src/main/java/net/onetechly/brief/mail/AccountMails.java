package net.onetechly.brief.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Writes the two emails the application sends, and hands them to the Mailer (2.4).
 *
 * The links point at the web app, which reads the secret from the address and calls the API:
 *
 *     https://briefmessage.net/?verify=<secret>     confirm an email address
 *     https://briefmessage.net/?reset=<secret>      choose a new password
 *     https://briefmessage.net/?invite=<secret>     create an account on a closed board (2.5)
 *
 * Where the links point is configuration (brief.public-url, environment variable
 * BRIEF_PUBLIC_URL), never the Host header of the request that asked for the mail. A request
 * can claim any host name; a link built from it could lead a member to someone else's site.
 */
@Service
public class AccountMails {

    private final Mailer mailer;
    private final String publicUrl;

    public AccountMails(Mailer mailer, @Value("${brief.public-url:http://localhost:8080}") String publicUrl) {
        this.mailer = mailer;
        String url = publicUrl == null || publicUrl.isBlank() ? "http://localhost:8080" : publicUrl.trim();
        this.publicUrl = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    /** The address the links point at, without a slash at the end. */
    public String publicUrl() {
        return publicUrl;
    }

    public void sendVerification(String to, String username, String secret) {
        mailer.send(new Mail(to, "Confirm your email address for Brief!",
                "Hello " + username + ",\n\n"
                        + "Please confirm that this address is yours by opening this link:\n\n"
                        + publicUrl + "/?verify=" + secret + "\n\n"
                        + "The link works once, for 24 hours. Until you have used it you can read on Brief! but not post.\n\n"
                        + "If you did not create an account on Brief!, you can ignore this message.\n"));
    }

    /** The address of an invitation link (2.5). */
    public String invitationLink(String secret) {
        return publicUrl + "/?invite=" + secret;
    }

    /** An invitation to join board 1, for someone without an account (2.5): the mail of 2.5 to 3.0, word for word. */
    public void sendInvitation(String to, String inviterName, String secret, long days) {
        sendInvitation(to, inviterName, null, false, secret, days);
    }

    /**
     * An invitation to join a board (3.1.0). {@code boardName} null means board 1, which the mail
     * calls "Brief!" as it always did. {@code hasAccount}: the address already has an account (on
     * another board), so the mail asks them to sign in instead of creating one.
     */
    public void sendInvitation(String to, String inviterName, String boardName, boolean hasAccount, String secret, long days) {
        String where = boardName == null ? "Brief!" : "\"" + boardName + "\" on Brief!";
        // The subject names no board: a name is chosen by whoever created the board, and a subject
        // line is what a stranger reads first (independent review of 3.1.0). The text names it.
        String subject = boardName == null ? inviterName + " invited you to Brief!" : inviterName + " invited you to a board on Brief!";
        mailer.send(new Mail(to, subject,
                "Hello,\n\n"
                        + inviterName + " has invited you to " + where + ", a small message board where every post fits in 255 characters.\n\n"
                        + (hasAccount
                                ? "You already have an account. To join, open this link, signed in to that account:\n\n"
                                : "To create your account, open this link:\n\n")
                        + invitationLink(secret) + "\n\n"
                        + "The link works once, for " + (days == 1 ? "one day" : days + " days") + "."
                        + (hasAccount ? "" : " Your account will use this email address, already confirmed.") + "\n\n"
                        + "If you do not know " + inviterName + ", you can ignore this message: nothing happens unless you open the link.\n"));
    }

    /**
     * 2.9, step 1 of a change of address: the current address approves it. The new address is
     * shown in full: this is the confirmed inbox of the account, and its owner must see what they
     * are approving. Nothing goes to the new address before the approval.
     *
     * The link opens a page that shows the change with two buttons, Approve and "This wasn't me":
     * opening the link does nothing by itself (independent review of 2.9.0: one curious click, or
     * a mail scanner that runs scripts, must not approve a change).
     */
    public void sendEmailChangeApproval(String to, String username, String newAddress, String secret) {
        mailer.send(new Mail(to, "Approve the change of your Brief! email address",
                "Hello " + username + ",\n\n"
                        + "Someone signed in to your Brief! account asked to change its email address to " + newAddress + ".\n\n"
                        + "Open this link to approve it, or to say it was not you:\n\n"
                        + publicUrl + "/?approve=" + secret + "\n\n"
                        + "If you approve, we send a link to " + newAddress + " to finish. The link works once, for 24 hours. "
                        + "Until the change is finished, this address stays on the account.\n\n"
                        + "If it was not you, nothing changes unless you approve. Someone may know your password: choose "
                        + "\"This wasn't me\" on the page, then change your password in Your account at " + publicUrl
                        + ", or use \"Forgot password?\" with this address.\n"));
    }

    /** 2.9, step 2: the link that confirms the new address, sent once the current address has approved. */
    public void sendEmailChange(String to, String username, String secret) {
        mailer.send(new Mail(to, "Confirm your new email address for Brief!",
                "Hello " + username + ",\n\n"
                        + "You asked to use this address for your Brief! account, and approved it from your current address. "
                        + "To finish, open this link:\n\n"
                        + publicUrl + "/?verify=" + secret + "\n\n"
                        + "The link works once, for 24 hours. Until you open it, your account keeps its current address.\n\n"
                        + "If you did not ask for this, ignore this message: nothing changes.\n"));
    }

    /** 2.9: tells the old address that the change is done (it approved it; this closes the loop). */
    public void sendEmailChanged(String to, String username, String newAddress) {
        mailer.send(new Mail(to, "Your Brief! email address was changed",
                "Hello " + username + ",\n\n"
                        + "Your Brief! account now uses " + masked(newAddress) + " instead of this address. "
                        + "Password links and notices go there from now on.\n\n"
                        + "If that was not you, write to support@briefmessage.net.\n"));
    }

    /** 2.9: tells the member that the password was changed while signed in. */
    public void sendPasswordChanged(String to, String username) {
        mailer.send(new Mail(to, "Your Brief! password was changed",
                "Hello " + username + ",\n\n"
                        + "The password of your Brief! account was just changed, and every other device was signed out.\n\n"
                        + "If that was you, there is nothing to do.\n\n"
                        + "If it was not you, use \"Forgot password?\" at " + publicUrl + " to choose a new password now: "
                        + "it signs out everyone who is using the account.\n"));
    }

    /** "jane@example.com" becomes "j***@example.com". */
    static String masked(String address) {
        int at = address == null ? -1 : address.indexOf('@');
        if (at < 1) {
            return "a new address";
        }
        return address.charAt(0) + "***" + address.substring(at);
    }

    public void sendPasswordReset(String to, String username, String secret) {
        mailer.send(new Mail(to, "Choose a new password for Brief!",
                "Hello " + username + ",\n\n"
                        + "Someone asked to set a new password for your Brief! account. If that was you, open this link:\n\n"
                        + publicUrl + "/?reset=" + secret + "\n\n"
                        + "The link works once, for one hour. Setting a new password signs you out on every device.\n\n"
                        + "If it was not you, ignore this message: your password stays as it is.\n"));
    }
}
