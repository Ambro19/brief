package net.onetechly.brief.unit;

import net.onetechly.brief.config.StartupReport;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The line the application logs about its database when it has started. */
class StartupReportTest {

    private static String describe(String url) {
        return StartupReport.describe(url);
    }

    private static boolean isLocalFile(String url) {
        return StartupReport.isLocalFile(url);
    }

    @Test
    void namesEachKindOfDatabase() {
        assertEquals("Database: PostgreSQL (address and credentials hidden).", describe("jdbc:postgresql://dpg-abc-a:5432/brief"));
        assertEquals("Database: H2 file ./h2/brief-spring on this machine.", describe("jdbc:h2:file:./h2/brief-spring"));
        assertEquals("Database: H2 in memory. Everything is forgotten when the application stops.",
                describe("jdbc:h2:mem:brief-contract;DB_CLOSE_DELAY=-1"));
        assertEquals("Database: jdbc:mysql (address and credentials hidden).", describe("jdbc:mysql://localhost:3306/brief?user=a&password=b"));
        assertEquals("Database: not set.", describe(null));
        assertEquals("Database: unknown (address and credentials hidden).", describe("postgres://u:p@host/db"));
    }

    @Test
    void neverShowsWhatFollowsTheQuestionMark() {
        // A JDBC address can carry a user name and a password there.
        String line = describe("jdbc:postgresql://host:5432/brief?user=brief&password=hunter2&sslmode=require");
        assertEquals("Database: PostgreSQL (address and credentials hidden).", line);
        assertFalse(line.contains("hunter2"));
    }

    @Test
    void neverShowsTheHostTheUserOrThePassword() {
        // 3.2.0: the address itself is hidden too, and so is a user name or password written into it.
        for (String url : new String[]{
                "jdbc:postgresql://dpg-d1abc-a.oregon-postgres.render.com:5432/brief_db",
                "jdbc:postgresql://brief:s3cret@dpg-d1abc-a:5432/brief_db?sslmode=require",
                "jdbc:mysql://root:hunter2@db.internal/brief"}) {
            String line = describe(url);
            for (String secret : new String[]{"dpg", "render.com", "5432", "brief_db", "s3cret", "hunter2", "root", "db.internal"}) {
                assertFalse(line.contains(secret), line + " shows " + secret);
            }
        }
    }

    @Test
    void anH2FileShowsNoSettings() {
        assertEquals("Database: H2 file ./h2/brief on this machine.", describe("jdbc:h2:file:./h2/brief;USER=sa;PASSWORD=pw"));
    }

    @Test
    void theSignupLineSaysWhoCanStartABoard() {
        assertTrue(StartupReport.describeSignup(true).startsWith("Sign-up: open."));
        assertTrue(StartupReport.describeSignup(false).startsWith("Sign-up: by invitation"));
    }

    @Test
    void onlyAnH2FileCountsAsStoredInsideTheContainer() {
        assertTrue(isLocalFile("jdbc:h2:file:./h2/brief-spring"));
        assertFalse(isLocalFile("jdbc:h2:mem:x"));
        assertFalse(isLocalFile("jdbc:postgresql://host/db"));
        assertFalse(isLocalFile(null));
    }

    @Test
    void theBoardLineSaysWhoCanUseIt() {
        assertEquals("Board: open. Anyone can read, and anyone can create an account.", StartupReport.describeBoard(false));
        assertEquals("Board: closed. Creating an account needs an invitation; reading needs a sign-in.",
                StartupReport.describeBoard(true));
    }
}
