-- Brief! 2.9: changing a confirmed email address.
--
-- A member who asks for a new address keeps the old one until the new one is confirmed. The new
-- address waits in pending_email. First the current address approves the change (account_token,
-- purpose "approve"); then a link goes to the new address (purpose "change"), which moves it into
-- email when it is opened. So an account is never left without a confirmed address, a typo in the
-- new one locks nobody out, and a stolen password alone cannot move an account to another inbox.
--
-- pending_email is not unique: two accounts may ask for the same new address; the first to confirm
-- it gets it, and the unique constraint on email refuses the second. pending_email_until is when
-- its link expires; an expired pending address is cleared within the hour (Privacy notice).
--
-- account_token.address (independent review of 2.9.0): the address a link is about. The links of
-- a change act only on the address they were made for. Null for the links of 2.4 to 2.8, whose
-- address is the account's own.
--
-- Written in the SQL that H2 and PostgreSQL share, like V1 to V6. No apostrophes in comments.

alter table account add column pending_email varchar(254);
alter table account add column pending_email_until bigint;
alter table account_token add column address varchar(254);
