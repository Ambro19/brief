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
 * Migration V9 (3.1.0) on a database as 3.0.0 left it: board 1 with its members and posts.
 * Same approach as MigrationV8Test: Flyway up to 8, fill, then 9.
 */
class MigrationV9Test {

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
    void aDatabaseAsThreeZeroZeroLeftIt() throws Exception {
        url = "jdbc:h2:mem:v9-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        flywayUpTo("8").migrate();
        run("insert into account (username, username_key, password) values ('AmbroLum', 'ambrolum', 'h')",
                "insert into board_member (board_id, account_id, joined_at) values (1, 1, 1796860800)",
                "insert into message (board_id, posted_by, message_text, time_posted_epoch) values (1, 1, 'hello', 1796860900)");
        flywayUpTo("9").migrate();
    }

    @Test
    void boardOneKeepsEverythingAndHasNoStoredOwner() throws Exception {
        assertEquals(1, count("select count(*) from board where board_id = 1 and owner_id is null"),
                "board 1 is run by the setting BRIEF_OWNER_USERNAME, not by a stored owner");
        assertEquals(1, count("select count(*) from message where board_id = 1"));
        assertEquals(1, count("select count(*) from board_member where board_id = 1"));
    }

    @Test
    void aPostOrAnInvitationMustNameItsBoardNow() {
        assertThrows(SQLException.class, () -> run(
                "insert into message (posted_by, message_text, time_posted_epoch) values (1, 'no board', 1)"));
        assertThrows(SQLException.class, () -> run(
                "insert into invitation (inviter_id, token_hash, created_at, expires_at) values (1, 'hash-x', 1, 2)"));
    }

    @Test
    void aBoardsOwnerIsAnAccountAndLeavesNoDanglingIdWhenDeleted() throws Exception {
        run("insert into account (username, username_key, password) values ('Zoe', 'zoe', 'h')",
                "insert into board (name, owner_id, created_at) values ('Team', 2, 1796900000)");
        assertThrows(SQLException.class, () -> run("insert into board (name, owner_id, created_at) values ('Ghost', 424242, 1)"));

        run("delete from account where account_id = 2");

        assertEquals(1, count("select count(*) from board where name = 'Team' and owner_id is null"));
    }
}
