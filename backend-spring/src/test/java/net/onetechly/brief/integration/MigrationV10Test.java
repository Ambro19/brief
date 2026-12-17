package net.onetechly.brief.integration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Migration V10 (3.2.0) on a database as 3.1.0 left it: board 1 and a board of a member's own.
 * Same approach as MigrationV9Test: Flyway up to 9, fill, then 10.
 */
class MigrationV10Test {

    private String url;

    private Flyway flywayUpTo(String version) {
        return Flyway.configure().dataSource(url, "sa", "sa").locations("classpath:db/migration").target(version).load();
    }

    private int count(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection(url, "sa", "sa"); Statement s = c.createStatement();
             ResultSet r = s.executeQuery(sql)) {
            r.next();
            return r.getInt(1);
        }
    }

    private void run(String... statements) throws SQLException {
        try (Connection c = DriverManager.getConnection(url, "sa", "sa"); Statement s = c.createStatement()) {
            for (String sql : statements) {
                s.execute(sql);
            }
        }
    }

    @BeforeEach
    void aDatabaseAsThreeOneZeroLeftIt() throws Exception {
        url = "jdbc:h2:mem:v10-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        flywayUpTo("9").migrate();
        run("insert into account (username, username_key, password) values ('AmbroLum', 'ambrolum', 'h')",
                "insert into account (username, username_key, password) values ('Xiggyorn', 'xiggyorn', 'h')",
                "insert into board_member (board_id, account_id, joined_at) values (1, 1, 1796860800)",
                "insert into board (name, owner_id, created_at) values ('Family Chat', 2, 1796900000)",
                "insert into board_member (board_id, account_id, joined_at) values (2, 2, 1796900000)",
                "insert into message (board_id, posted_by, message_text, time_posted_epoch) values (2, 2, 'hello', 1796900100)");
        flywayUpTo("10").migrate();
    }

    @Test
    void noBoardIsSuspendedAndNothingElseChanges() throws Exception {
        assertEquals(2, count("select count(*) from board where suspended_at is null"));
        assertEquals(1, count("select count(*) from board where board_id = 2 and owner_id = 2"));
        assertEquals(1, count("select count(*) from board where board_id = 1 and owner_id is null"),
                "board 1's owner is written at start-up by the application, not by the migration");
        assertEquals(1, count("select count(*) from message where board_id = 2"));
    }

    @Test
    void aSuspensionIsATimeAndCanBeLifted() throws Exception {
        run("update board set suspended_at = 1797000000 where board_id = 2");
        assertEquals(1, count("select count(*) from board where suspended_at = 1797000000"));
        run("update board set suspended_at = null where board_id = 2");
        assertEquals(0, count("select count(*) from board where suspended_at is not null"));
    }
}
