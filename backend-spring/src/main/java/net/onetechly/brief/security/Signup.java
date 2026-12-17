package net.onetechly.brief.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Whether someone without an invitation may sign up on a closed board by starting a board of
 * their own (3.2.0). The setting is brief.signup (environment variable BRIEF_SIGNUP):
 *
 *   invitation (the default):  as in 2.5 to 3.1, a newcomer needs an invitation.
 *   open:                      a newcomer may also create an account together with a new board,
 *                              which they run. They join nobody else's board: other boards
 *                              still need an invitation from whoever runs them.
 *
 * An open board (BRIEF_BOARD=open) needs no invitation anyway; there a newcomer who names a board
 * starts it, and one who does not joins board 1, as before.
 *
 * The default keeps a server as it was: the front door opens only when the operator sets it.
 */
@Component
public class Signup {

    private final boolean open;

    /** The constructor Spring uses: open sign-up needs strict mode (independent review of 3.2.0). */
    @org.springframework.beans.factory.annotation.Autowired
    public Signup(AuthMode mode, @Value("${brief.signup:}") String setting) {
        this(setting);
        if (open && !mode.isStrict()) {
            throw new IllegalStateException("BRIEF_SIGNUP=open needs BRIEF_AUTH_MODE=strict: in compat mode nobody "
                    + "confirms an address, so open sign-up would let anyone post and invite at once.");
        }
    }

    /** For tests: the setting alone. */
    public Signup(String setting) {
        String value = setting == null ? "" : setting.trim().toLowerCase(Locale.ROOT);
        switch (value) {
            case "open" -> open = true;
            case "", "invitation" -> open = false;
            default -> throw new IllegalStateException("BRIEF_SIGNUP (brief.signup) must be \"open\" or \"invitation\"");
        }
    }

    /** True if a newcomer may start a board without an invitation. */
    public boolean isOpen() {
        return open;
    }

    /** "open" or "invitation". The web app reads this from GET /health. */
    public String name() {
        return open ? "open" : "invitation";
    }
}
