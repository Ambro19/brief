-- Brief! 3.2.0: the operator can suspend a board (milestone M4, third of three releases).
--
-- From 3.2.0 anyone may sign up and start a board, so whoever runs the service (the operator,
-- named by BRIEF_OWNER_USERNAME) needs a way to stop a board that is used for spam or abuse,
-- without reading what is on it.
--
-- board.suspended_at  seconds since 1970 when the operator suspended the board; empty while it is
--                     not suspended. A suspended board is kept as it is, but its members cannot
--                     read or write on it, and its invitations do not work, until the suspension
--                     is lifted.
--
-- Written in the SQL that H2 and PostgreSQL share, like V1 to V9. No apostrophes in comments.

alter table board add column suspended_at bigint;
