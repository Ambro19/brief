package net.onetechly.brief.unit;

import net.onetechly.brief.security.AuthMode;
import net.onetechly.brief.security.Signup;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 3.2.0: the setting BRIEF_SIGNUP. */
class SignupTest {

    @Test
    void byInvitationUnlessOpen() {
        assertFalse(new Signup("").isOpen());
        assertFalse(new Signup("invitation").isOpen());
        assertTrue(new Signup(" Open ").isOpen());
        assertEquals("open", new Signup("open").name());
        assertEquals("invitation", new Signup("").name());
    }

    @Test
    void anUnknownValueStopsTheStart() {
        assertThrows(IllegalStateException.class, () -> new Signup("yes"));
    }

    @Test
    void openSignupNeedsStrictMode() {
        assertThrows(IllegalStateException.class, () -> new Signup(new AuthMode("compat"), "open"));
        assertTrue(new Signup(new AuthMode("strict"), "open").isOpen());
        assertFalse(new Signup(new AuthMode("compat"), "").isOpen());
    }
}
