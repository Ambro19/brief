-- Brief! 3.1.0: boards of their own (milestone M4, second of three releases).
--
-- From this version a member can create a board, invite people onto it, and switch between the
-- boards they are on. Each board created from now on stores who runs it.
--
-- board.owner_id  the member who created the board and runs it: who may invite onto it and see
--                 its invitations. Board 1 keeps its owner from the setting BRIEF_OWNER_USERNAME,
--                 as in 2.5 to 3.0, so its owner_id stays empty. If the owner account is deleted
--                 the column is emptied (on delete set null); the application refuses to delete
--                 the owner of a board that still has other members, so that only happens to a
--                 board nobody else is on, which is deleted with the account.
--
-- The defaults of V8 go. They were there for the minutes of the 3.0.0 deploy, when 2.9.2 still
-- served and wrote posts and invitations without a board. 3.0.0 always names the board, so from
-- now on the database refuses a post or an invitation that does not.
--
-- Written in the SQL that H2 and PostgreSQL share, like V1 to V8. No apostrophes in comments.

alter table board add column owner_id integer;
alter table board add constraint fk_board_owner
    foreign key (owner_id) references account (account_id) on delete set null;
-- "Which boards does this member run?" (the limit on creating boards, deleting an account).
create index idx_board_owner on board (owner_id);

alter table message alter column board_id drop default;
alter table invitation alter column board_id drop default;
