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
 * Migration V8 (3.0.0) on a database that already holds data, as briefmessage.net does.
 *
 * Every other test starts from an empty database: Flyway runs V1 to V8 at once and the test then
 * writes its own rows. That proves the shape of the tables, not what V8 does to rows that were
 * there before it. This test does what the deploy will do: it builds a database at version 7,
 * fills it the way 2.9.2 left it (members, posts, a mention, invitations), runs V8, and checks
 * that everything landed on board 1 and nothing was lost.
 *
 * No Spring here: Flyway and plain JDBC against a fresh in-memory H2 database per test.
 */
class MigrationV8Test {

    private String url;

    private Flyway flywayUpTo(String version) {
        return Flyway.configure()
                .dataSource(url, "sa", "sa")
                .locations("classpath:db/migration")
                .target(version)
                .load();
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, "sa", "sa");
    }

    private int count(String sql) throws SQLException {
        try (Connection c = connect(); Statement s = c.createStatement(); ResultSet r = s.executeQuery(sql)) {
            r.next();
            return r.getInt(1);
        }
    }

    private void run(String... statements) throws SQLException {
        try (Connection c = connect(); Statement s = c.createStatement()) {
            for (String sql : statements) {
                s.execute(sql);
            }
        }
    }

    @BeforeEach
    void aDatabaseAsTwoNineTwoLeftIt() throws Exception {
        url = "jdbc:h2:mem:v8-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        flywayUpTo("7").migrate();
        run(
                "insert into account (username, username_key, password, email) values ('AmbroLum', 'ambrolum', 'h', 'owner@example.test')",
                "insert into account (username, username_key, password) values ('Tyma', 'tyma', 'h')",
                "insert into account (username, username_key, password) values ('evanbohn', 'evanbohn', 'h')",
                "insert into message (posted_by, message_text, time_posted_epoch) values (1, 'welcome, Tyma', 1795000000)",
                "insert into message (posted_by, message_text, time_posted_epoch) values (2, 'thanks', 1795000100)",
                "insert into mention (message_id, account_id) values (1, 2)",
                "insert into invitation (inviter_id, email, token_hash, created_at, expires_at, used_at, used_by) "
                        + "values (1, 'evan@example.test', 'hash-used', 1795000000, 1795600000, 1795000500, 3)",
                "insert into invitation (inviter_id, email, token_hash, created_at, expires_at) "
                        + "values (1, 'keron@example.test', 'hash-pending', 1795000000, 1795600000)");
        flywayUpTo("8").migrate();
    }

    @Test
    void everyoneAndEverythingIsOnBoardOne() throws Exception {
        assertEquals(1, count("select count(*) from board"));
        assertEquals(1, count("select count(*) from board where board_id = 1 and name = 'Brief!'"));

        assertEquals(3, count("select count(*) from board_member where board_id = 1"), "every account is a member of board 1");
        assertEquals(3, count("select count(distinct account_id) from board_member"));
        assertEquals(2, count("select count(*) from message where board_id = 1"), "every post is on board 1");
        assertEquals(2, count("select count(*) from invitation where board_id = 1"), "every invitation is for board 1");
    }

    @Test
    void nothingElseChanged() throws Exception {
        assertEquals(3, count("select count(*) from account"));
        assertEquals(2, count("select count(*) from message"));
        assertEquals(1, count("select count(*) from mention where message_id = 1 and account_id = 2"));
        assertEquals(1, count("select count(*) from message where message_id = 1 and posted_by = 1 "
                + "and message_text = 'welcome, Tyma' and time_posted_epoch = 1795000000"));
        assertEquals(1, count("select count(*) from invitation where token_hash = 'hash-used' and used_by = 3"));
        assertEquals(1, count("select count(*) from invitation where token_hash = 'hash-pending' and used_at is null"));
    }

    @Test
    void afterTheMigrationABoardCannotBeNullAndTheNextBoardIsTwo() throws Exception {
        assertThrows(SQLException.class, () -> run(
                "insert into message (board_id, posted_by, message_text, time_posted_epoch) values (null, 1, 'null board', 1)"));
        assertThrows(SQLException.class, () -> run(
                "insert into invitation (board_id, inviter_id, token_hash, created_at, expires_at) values (null, 1, 'hash-x', 1, 2)"));
        // A row written by 2.9.2 during the deploy names no board, and lands on board 1.
        run("insert into message (posted_by, message_text, time_posted_epoch) values (1, 'from 2.9.2', 1)");
        assertEquals(1, count("select count(*) from message where message_text = 'from 2.9.2' and board_id = 1"));
        run("insert into board (name, created_at) values ('Second', 1796860800)");
        assertEquals(1, count("select count(*) from board where board_id = 2 and name = 'Second'"));
    }

    @Test
    void anAccountDeletedLaterTakesItsMembershipWithIt() throws Exception {
        run("delete from invitation where used_by = 3", "delete from account where account_id = 3");

        assertEquals(0, count("select count(*) from board_member where account_id = 3"));
        assertEquals(2, count("select count(*) from board_member"));
    }
}
