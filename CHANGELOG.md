# Changelog

## 3.2.1 - 2026-12-18

**The app on a phone.** Web app only: no server change, no database change.

- **A slim bar instead of the side column.** On a phone, a signed-in member used to scroll past the big
  "Brief!", their name, the board list, "Leave this board", six buttons, the server status, four links and
  the install note before reaching a board: its posts began halfway down the second screen. Now the top is
  one bar that stays put while scrolling: "Brief!" with the server dot, **Mentions** (with the count of new
  ones) and **Menu**, and under it the board picker for members on more than one board. The composer and
  the first posts are on the first screen.
- **Menu** opens in place under the bar: who is signed in, the board's posts, Your posts, Invite people,
  New board, Your account, Operator (for the operator), Sign out, then "Leave this board" (asked twice, as
  before) and the Help, Terms, Privacy and API docs links. It closes on a choice, on Escape or on a tap
  outside; the keyboard moves into it and back to Menu.
- **Help, Terms, Privacy and API docs close the page**, after the posts, as on most sites, and are in the
  menu too. The server status shows its words only when something is wrong.
- **The install note** (open it in Chrome, for Samsung Internet; Install on other browsers) sits at the end
  of the page and has **Not now**, which hides it on that device for good.
- **The stray dot** above the right end of the ruler was the composer's drag handle, which a finger cannot
  use: it is gone on touch screens and stays on a desktop.
- A desktop or tablet wider than 880 pixels looks exactly as in 3.2.0. Visitors who are not signed in see the
  same pages as before. A phone turned on its side lets the bar scroll away, to keep the little height free.
- **Independent review**, all fixed: the menu now also closes when the page or board changes another way
  (leaving a board, the back gesture); the "You left …" note shows above the bar; after a menu choice the
  keyboard stays on the bar; links and focused posts stop just under the bar instead of behind it; the menu
  fits short screens on older browsers too; only one install note exists at a time (it could come back after
  turning a tablet); the server status is no longer read out on every page; the menu closes when a tablet is
  turned past 880 pixels; "Not now" is big enough for a finger; the count of new mentions is read out
  properly by screen readers (on a desktop too).
- **Tests:** 16 new browser checks at a phone's size (48 in all); 48 planted web bugs, all caught, 18 of them
  new. Server: 575 tests, unchanged.

## 3.2.0 - 2026-12-17

**The front door (milestone M4, third of three releases).** Anyone can find out what Brief! is and, when the
operator opens sign-up, start a board of their own. The operator of the service is no longer just the owner
of board 1.

- **Front page:** a visitor on a closed site who comes without a link now sees what Brief! is before any
  form: the headline "Say it in 255.", a real composer with the 255-character ruler to type into, how it
  works in three steps, an example board, who it is for, and early-access pricing (free; paid plans announced
  at least 30 days ahead, as the pricing page says). Light and dark, phone and desktop. A visitor with an
  invitation, reset, confirmation or approval link goes straight to what the link is for, as before.
- **Start a board** (`BRIEF_SIGNUP=open`, new setting, default `invitation`): `POST /register` with `board`
  creates the account together with a new board it runs. The newcomer joins no other board. Posting and
  inviting wait for the confirmed address. Five tries to start a board per address within 15 minutes, and at
  most 60 new boards an hour from everyone together, boards started by members counted too (in the database). An invitation and a new board
  in one request are refused. Refused at start-up in compat mode, where nobody confirms an address. `GET /health` adds `signup`. Until the setting is `open`, the front
  page says joining is by invitation and offers only *Sign in*.
- **Inviting needs a confirmed address** (`POST /invitations` and `/invitations/link`), like posting.
- **Operator:** `BRIEF_OWNER_USERNAME` now names the operator of the service. `GET /me` adds `is_operator`,
  and the operator sees *Operator* in the web app: counts of accounts, boards and posts, and one line per
  board (owner, members, posts, started). Never post text, addresses or member lists: the server does not
  send them. Only the operator cannot delete their account.
- **Suspending a board** (`POST /operator/boards/{id}/suspend`, `/lift`, migration V10 `board.suspended_at`):
  nothing on a suspended board can be read or written by anyone, its invitations stop working, and
  `GET /boards` marks it `suspended`, so its members see a notice instead of an empty board. Nobody can leave
  it while it is suspended; members can still delete their accounts (which deletes their posts, as always).
  The operator cannot suspend a board they run, nor board 1.
- **Board 1 is an ordinary board:** at start-up the member named by `BRIEF_OWNER_USERNAME` is stored as its
  owner, once (`FirstBoardOwner`). From then on its owner can leave it, which hands it to the member who joined
  first, and it never goes back to the setting unless nobody is left. Board 1 itself is never deleted.
- **Start-up log:** the database line names only the kind of database ("PostgreSQL (address and credentials
  hidden)"), never host, port, name, user or password. Flyway's and the connection pool's own lines, which
  named the address and the database user, are no longer written (they come back as warnings on a problem). New lines for sign-up and for suspended boards; the
  owner line is now the operator line.
- **Web app:** *Start a board* in the account form (with a board name), a card that recognises one's own
  invitation link (no more "Join" for a board one runs), *Back to <board name>* instead of *Back to everyone*,
  *Leave this board* for board 1 too.
- **Independent review:** no way into another board, past a suspension, or into the operator page found. Fixed
  from it: a suspended board could be left (and so emptied); the account page was hidden behind the suspended
  notice; Flyway and the connection pool still logged the database address; the in-memory sign-up limit
  could be reset (now also a cap in the database); board 1 could be suspended; the start-up could overwrite a
  hand-over made at the same moment (now one conditional update); open sign-up in compat mode; the front page
  hid a notification's link; operator buttons without the board's name for screen readers. Noted for later:
  the operator page makes three counts per board with no paging (fine for hundreds of boards); accounts that
  never confirm their address are not removed yet; a 3.1.0 instance running beside 3.2.0 during the deploy
  ignores suspensions, and after board 1 is handed over a rollback to 3.1.0 could delete board 1 if its last
  member left there.
- **API reference:** `board` in `Registration`, `signup` in health, `is_operator`, `suspended`, the operator
  endpoints, and a "New in 3.2" paragraph.
- **Tests:** `StartABoardTest` (9), `OperatorTest` (9), `MigrationV10Test`, `FirstBoardOwnerTest`, more in
  `OwnBoardsTest`, `AccountServiceTest` and `StartupReportTest`, `SignupTest`. Web app: 34 browser checks; 30 of 30 planted bugs
  caught. Stage 2 for the server: `backend-spring/tools/plant-bugs-3.2.0.ps1` (39 bugs, 39 caught here).

## 3.1.0 - 2026-12-11

**Boards of their own (milestone M4, second of three releases).** A member creates a board, invites people
onto it, and changes between their boards. Members who are on one board see the app as before, with one
new button, *New board*.

- **Creating a board** (`POST /boards`): any member who may post; they run the board and are its only
  member until they invite people. Up to 10 boards each (no plans or prices yet). `GET /boards` lists a
  member's boards with whether they run each and how many members it has.
- **Choosing a board:** the web app sends `X-Brief-Board` with every signed-in request, so a post always
  lands on the board on screen. A board the caller is not on is a 403. Without the header, the caller's
  first board (what 3.0 did). Visitors who are not signed in read board 1.
- **Who runs a board** (`security/BoardOwnership`): board 1 keeps its owner from `BRIEF_OWNER_USERNAME`;
  a created board stores its owner (migration V9, `board.owner_id`). Invitations, `is_owner` in `GET /me`,
  and deleting an account all ask the same place.
- **Invitations onto a board:** the owner of a board invites onto it with the endpoints of 2.5. An address
  that already has an account (on another board) gets a mail asking them to sign in and join, not to
  create a second account; `POST /invitations/accept` joins with the account signed in. A mailed invitation
  joins only the account whose confirmed address it is; a link to pass on works for whoever holds it.
  `POST /invitations/lookup` adds `board` and `has_account`.
- **A board always has someone who runs it.** When its owner leaves it (`POST /boards/{id}/leave`, new) or
  deletes their account, it goes to the member who joined it first, or is deleted with everything on it when
  nobody else is on it. Leaving a board deletes one's posts on it; one's last board cannot be left. Board 1's
  owner is still the setting, and still cannot leave it or delete their account.
- **Invitation mail from created boards:** the subject names no board (a name is chosen by whoever created
  it), the owner of a created board sends at most 20 invitations a day (counting every invitation they sent that
  day, board 1 included), and a board name may not hold the invisible characters that turn text backwards.
- **Notifications:** a mention opens `/?board=<id>#/mentions`, board 1 included, and the app opens on that
  board.
- **Independent review:** no compile errors and no way into another board found. It asked for: a way for an
  owner to delete their account once others had joined (now hand-over), fewer invitation mails from created
  boards and no board name in the subject, the board named in every notification, "sign in and join" only
  for a confirmed address, a 500 when two accepts race (now answered as joined), a missing `@Autowired`
  (found before the review), and smaller web app fixes (a board one is no longer on, mentions read before
  the board is certain). Not fixed, noted for later: a board limit of 10 can be passed by two requests at the
  same instant, or by a hand-over; an account deleted at the same instant as someone registers onto its
  board; an address held by an account that never confirmed it cannot join through an invitation mailed to it.
- **Web app:** a board list at the top left (with more than one board) with *Leave this board*, *New board*, a card to join when an
  invitation link is opened signed in, the board's name as the heading, *Sign in* first when an invitation
  is for an address that already has an account. Changing boards starts the app afresh on the new board,
  without reloading the page. Mentions read are remembered per board.
- **Migration V9:** `board.owner_id`, and the board defaults of V8 dropped (3.0.0 always names the board).
  The start-up repair of 3.0.0 (`BoardMembershipRepair`) is gone with them.
- **API reference:** the boards endpoints, the header on every board-scoped endpoint, and a "New in 3.1" paragraph.
- **Help:** the FAQ explains boards of one's own, joining with an existing account, and deleting an account.
- **Tests:** `OwnBoardsTest` (18 tests, through the API) and `MigrationV9Test`; unit tests for invitations
  onto created boards and for the notification address. Web app: 18 browser checks, 16 of 16 planted bugs
  caught. Stage 2 for the server: `backend-spring/tools/plant-bugs-3.1.0.ps1` (28 bugs).

## 3.0.0 - 2026-12-10

**Boards underneath (milestone M4, first of three releases).** Until now the whole database was one board.
From this version a board is a row, and every post, membership and invitation names the board it belongs to.
Nothing a member sees changes: the board that existed becomes board 1, and everyone and everything on
briefmessage.net is moved onto it by migration V8. 3.1.0 lets members create boards of their own; 3.2.0 adds
the front door for newcomers.

- **Migration V8** adds `board` and `board_member`, and a `board_id` to `message` and `invitation`, filled
  with 1. The column keeps a default of 1 for the minutes of the deploy, when 2.9.2 still serves and writes
  rows without a board; the application itself always writes the board, and a null is refused. 3.1.0 drops
  the default.
- **Every query names the board.** `security/CurrentBoard` decides the board of a request: the signed-in
  caller's, or board 1 for a visitor (an open board, compat mode). The services take it as a parameter and
  pass it to every query; the unscoped finders of 2.x are gone from `MessageRepository`.
- **The walls.** A post of another board answers as one that does not exist (empty body, or 400 for an
  edit). `GET /accounts` lists the caller's board; another board's member is 404. A name typed on one board
  never mentions, or notifies, someone on another. Whoever joins with an invitation joins the board it is
  for. `BRIEF_OWNER_USERNAME` runs board 1, as before.
- **The API is unchanged:** same paths, same JSON (a message still has exactly four fields). The API
  reference says what 3.0 means for each endpoint, and has the 2.9 paragraph of the documentation update.
- **Start-up log:** a new line, "Boards: 1. Board 1 has N members.", to check the migration after the deploy.
- **Start-up repair:** an account that 2.9.2 creates during the deploy has no membership; at the next
  start `BoardMembershipRepair` puts it on board 1 (a restart in Render runs it again).
- **Independent review:** no compile errors and no leaks found. It flagged the deploy overlap above (now
  handled), that an invitation for another board was still usable (now refused: the owner setting runs
  board 1 only), two test gaps (visitors and compat mode on a second board; ids that hid swapped arguments),
  and the MySQL study profile (a note in its header). For 3.1.0: "already a member" is checked across boards.
- **Tests:** `BoardIsolationTest` (14 tests, through the API) checks every wall; `MigrationV8Test` runs V8 on a
  database filled as 2.9.2 left it; the unit tests of messages, mentions, accounts and invitations gained
  board cases; `ContractTest` checks V8, visitors and compat mode on a second board. Stage 2, planting bugs,
  is `backend-spring/tools/plant-bugs-3.0.0.ps1`: 24 bugs, each must make a test fail.

## Documentation update - 2026-12-05 (no version change)

- **API reference:** the overview has a "New in 2.9" paragraph; `POST /password/change` says it cancels a
  pending change of address and retires earlier links. The three copies of `openapi.json` are identical.
- **Reports:** `docs/Brief_OTSR_v9_December2026.pdf` and `docs/Brief_Launch_Roadmap_v6.pdf`.

## 2.9.2 - 2026-12-02

**From the first pilot.** Three outside members joined by invitation (Tyma, Carter29, evanbohn), and the
board owner's own use turned up three things to fix. All in the web app; the server is unchanged.

- **Refresh starts the open page afresh.** On Invite people, Refresh read the list again but left
  "Invitation sent to ...", the link just shared and the typed address on screen, so the next invitation
  started from a cluttered card. Now Refresh clears them, as reloading the page would, and reads every list
  again; it also clears an earlier page notice. The same on Your account (a half-typed form is cleared).
  The automatic re-read every 15 seconds still leaves everything as it is.
- **Signing a device out says which device.** In "Where you're signed in", the only "Sign out" sat under the
  *other* devices. On the phone, the owner tapped it to sign the phone out, and signed the laptop out instead
  (the server did exactly what the button asked). Now the link reads "Sign out Edge on Windows" (the device's
  name; two devices with the same name also show when each was used), and the device in hand has its own
  "Sign out of this device". Help, FAQ: worded the same way.
- **"New email address" no longer gets the username.** A password manager that fills "Your password" in the
  Email address card also filled the username into the field above it ("Gilberto"). The card now asks for the
  password first, after a hidden username field (Chrome's recommended pattern), and the new address after it,
  where no password manager looks for a username.

Web app files: `index-Dp5FkUzc.js` replaces `index-68H33ZeH.js`; the stylesheet is unchanged. Nothing to set in
Render, no migration.

### Independent review

One review of the finished change by a reviewer who had not written it. Nothing high; every finding fixed.

- **Medium:** Refresh pressed while a card was still waiting for the server (changing the password, turning
  notifications on) rebuilt the card, so its answer ("That password isn't right") was never shown. Now, while
  anything in the panel is busy, Refresh only reads the lists again and leaves the panel as it is.
- **Medium (older than 2.9.2):** in a tab whose token another tab had renewed ("Sign out everywhere else"),
  Sign out could take the renewed token over and stay signed in, and told the server with the old token. Now a
  chosen Sign out always signs out, with the newest token.
- **Medium:** password-manager extensions skip hidden fields, so the hidden username field alone might not stop
  the address being filled; hence the new field order.
- **Low:** two devices with the same name had identical links; they now show when each was used. A Refresh at
  the instant a new password is set could sign the member out; covered by the busy rule above.

### Verification

- Browser checks, 21, on the built app against a stand-in for the API that records every call: Refresh clears
  the sent message, the shared link and the typed address and reads the list again, while the 15-second re-read
  clears nothing; Refresh restarts Your account, but not while "Change password" waits for its answer, which is
  then shown; the device links name the device, and same-named devices differ; "Sign out Samsung Internet on
  Android" ends only that session and the laptop stays signed in; "Sign out of this device" goes through /logout,
  ends no other session, and uses the newest token after another tab renewed it; the field order and the hidden
  username field are in place.
- Deliberate bugs: 13, each undoing one part of these fixes. All 13 caught.
- Not checkable here: real password managers (Edge, Chrome, Safari, extensions). Worth one look on
  Your account after deploying: "New email address" should stay empty.
- The server tests: unchanged code; run `mvnw.cmd test` in `backend-spring` as usual (471).

## 2.9.1 - 2026-11-07

**Installing on Samsung phones.** A fix release, prompted by the first link sent to a friend. Opening
briefmessage.net on a Samsung phone and installing Brief! showed Google Play Protect's "Unsafe app blocked:
This app was built for an older version of Android and doesn't include the latest privacy protections."

**The cause is Samsung Internet, not Brief!.** When Samsung Internet (the browser Samsung phones open links in)
installs a web app, it has an Android package built for it on Samsung's side, and that package targets an old
Android version. On Android 14 and later Play Protect blocks such packages. The same web app installs cleanly
from Chrome, whose packages are built by Google. The problem has been reported to Samsung and is not
fixed yet; other web-app makers send Samsung Internet users to Chrome too. A site cannot change Samsung's package, so
Brief! now stops Samsung Internet from offering it.

Web app:

- **Samsung Internet no longer sees the web app manifest** (`index.html`): a small script in the page adds
  `<link rel="manifest">` for every browser except Samsung Internet. Without a manifest, Samsung Internet offers
  no app install (no button in its address bar, no "Install Brief!" in the sidebar), so the blocked package is never
  built; its menu's "Add page to > Home screen" still adds a plain shortcut. Chrome, Edge, Firefox and Safari get
  the manifest exactly as before.
- **The sidebar points to Chrome** in Samsung Internet on Android: "To install Brief! on this phone, open it in Chrome,
  sign in there, then choose Install." The link opens Brief! in Chrome (or, without Chrome, Chrome's page in the
  Play Store). Chrome keeps its own sign-in, hence "sign in there". A copy installed from Samsung Internet before
  2.9.1 keeps working, and shows the same tip ("For an app that stays up to date, install Brief! from Chrome").
- Help, FAQ: "My Samsung phone says Unsafe app blocked": what it means, that nothing was installed, and to use Chrome;
  "Can I use Brief! on my phone?" now says to install from Chrome on a Samsung phone.
- Using Brief! in Samsung Internet as a web page is unchanged: reading, posting, notifications.

No server change: the Java code, the database and the API are the same as 2.9.0 (only the version number
moves). Web app files: `index-68H33ZeH.js` replaces `index-B45prbi1.js`; the stylesheet is unchanged.

### Before you deploy

Nothing to set in Render. No migration. After pushing, the log shows `Building Brief! - Spring Boot edition 2.9.1`.

### Independent review

One review of the finished change by a reviewer who had not written it. Nothing high. Confirmed: the script
runs while the page is read, before anything that looks for a manifest, so Chrome, Edge, Firefox and Safari see it
as before; no Content-Security-Policy blocks it (none is set by Brief!; worth a glance at Cloudflare's rules); the
built page carries it unchanged; notifications in Samsung Internet need no manifest.

- **Medium, fixed:** the older FAQ entry still told Samsung users to choose an Install button they no longer see.
- **Medium, fixed:** members who installed from Samsung Internet earlier got no pointer to Chrome; that installed
  copy now shows the tip too.
- **Low, fixed:** the Chrome link showed in Samsung Internet for Windows, where it cannot work (now Android only);
  the tip and the FAQ now say to sign in again in Chrome; wording ("no app install").
- **Low, kept:** the Chrome link opens the board, not the view the member was on (the link format uses "#" for
  itself); on a very slow first load after the deploy, a phone may show the 2.9.0 page once (the service worker's
  copy), corrected on the next visit.
- **To check on a real iPhone once:** Add to Home Screen, open it, turn notifications on. Safari reads a manifest
  added by script, but this is the one path the checks here cannot reach.

### Verification

- Browser checks, 23, run on the built app as different browsers: Samsung Internet on Android (no manifest, no
  install offer, the Chrome tip and its link; also as an app installed from it earlier) and on Windows (no manifest,
  no Android link), Chrome on Android and Chrome on a computer (the manifest read without errors, and Chromium's own
  check finds nothing that blocks installing), and iPhone (manifest kept, since Add to Home Screen and its
  notifications need it; the Share tip unchanged). Plus the two FAQ entries.
- Deliberate bugs: 11, each breaking the fix in a different way (the Samsung test inverted or too narrow, the
  manifest never added or kept for Samsung too, a wrong manifest address, the tip missing, shown everywhere, missing
  in an installed copy or shown on Windows, the Chrome link without Chrome or without its fallback). All 11 caught.
- The 471 server tests: unchanged code; run them as usual before pushing (`mvnw.cmd test` in `backend-spring`).

## 2.9.0 - 2026-10-29

**Ready for a team.** One milestone (M3e), as proposed in Roadmap v5: the three things a small team needs
before it is invited. A member can change their password and a confirmed email address without writing to
support, and the offer to turn on notifications appears on the board at the moment it means something: the
first time someone mentions the member.

**Nothing to set in Render.** No new variable; one migration (V7), applied by itself at start-up.

Spring Boot edition:

- **Change the password while signed in**: `POST /password/change` with `current_password` and `new_password`.
  - The current password is asked (403 if wrong); the new one follows the rule of the mode (400).
  - Every other device is signed out, as after "Sign out everywhere else", and every token from before 2.8.
    This device stays signed in: the answer carries its new token in `x-auth-token`.
  - The confirmed address is told ("Your Brief! password was changed"), with the way back in if it was not you.
  - Wrong passwords are counted together with sign-ins (five, then a pause), as for deleting an account. Only
    a wrong password counts: a weak new password after the right current one starts the count again.
  - A token from before 2.8 names no session to keep: 409, sign in again first.
- **Change a confirmed email address**: `POST /email/change` with `email` and `password`
  (migration `V7__pending_email.sql`: `account.pending_email`, `account.pending_email_until`, `account_token.address`).
  - Two links, each working once for 24 hours: first one to the **current** address (`/?approve=`), which
    opens a page showing the change with **Approve** and **This wasn't me**; only then one to the **new**
    address, to finish it. So a change needs the password **and** the current inbox: someone who learned the
    password cannot move the account to their own address. Opening the approval link does nothing by itself
    (a curious click, or a mail scanner, approves nothing), and nothing is sent to the new address before the
    approval. New endpoints for that page: `POST /email/change/approval` (what the link is about),
    `/email/change/approve` and `/email/change/deny`.
  - Until it is finished the account keeps its confirmed address, so a typo locks nobody out, and "Forgot
    password?" keeps going to the confirmed address. Afterwards the old address is told, and every link mailed
    before stops working (a password link to the old inbox above all). A new password does the same.
  - Refused: a wrong password (403, counted like a sign-in); an unconfirmed account (400: it corrects its
    address the 2.4 way); not an address, the same one, or another account's (400); an address whose mail
    bounced in the last day, the new one or the current one (422); a second request within a minute (429,
    counted before the address is looked at, so the answers cannot be used to test which addresses are taken).
  - `POST /email/change/cancel` forgets the change. Changing the password, or setting one through "Forgot
    password?", cancels it too: the approval mail tells a member who did not ask for the change to do exactly that.
  - Each link acts only on the address it was made for; a link of a cancelled or replaced request does nothing,
    and a new request retires the links of the one before.
    If another account takes the address in the meantime, 400 and nothing changes.
  - The second link uses `POST /email/verify`, as in 2.4. Its answer is now `{"email_changed": true|false}` (it was
    empty), so the page can say "your new address".
  - `GET /me` adds `pending_email`, `pending_email_bounced` and `pending_email_step` (`approve`, then `confirm`).
  - A change not finished in 24 hours is no longer shown, and is cleared (with the address in its links) within
    the hour after (the next time someone uses the board) by one targeted statement. Reading an account never writes it.
- `GET /health` reports `account_changes: "on"`, so the web app shows the new cards only to a server that has them.

Web app:

- **Your account**: an **Email address** card (for a confirmed address: the new one, the password, "Send
  confirmation link"; then "approve it at your current address", "Approved: open the link at the new address",
  "I've opened it", "Cancel the change") and a **Password** card
  (current, new, new again; the rule is said before anything is sent).
- **The notifications offer on the board**: once the member has been mentioned, a small card on Everyone offers
  to turn notifications on, with "Not now". It appears once per member in each browser; turning notifications on
  anywhere on that browser answers it too. It shows only where notifications are simply off (not blocked, not
  without "Stay signed in", not on an iPhone tab: Your account explains those).
- **The approval page** (`/?approve=`): who asked, from which address to which, **Approve** or **This wasn't me**
  (which cancels the change and says to change the password). Signed in or not: the link is the proof.
  Opening the second link: "Your new email address is confirmed. Brief! uses it from now on."
- Help: three FAQ entries (change the password, change the address, a mail about a change you did not ask for)
  and a line in Getting started. Privacy: a row for the pending address (kept 24 hours at most), the notices,
  "Your choices".

Web app files: `index-B45prbi1.js` and `index-BztcBf5A.css` replace `index-DHGFgW9f.js` and `index-BMrsFfYN.css`.

### Before you deploy

Nothing to do in Render or Resend. Push; the log must show
`Migrating schema "public" to version "7 - pending email"` and `Starting BriefApplication v2.9.0`.

**Going back to 2.8 after 2.9 has run** is safe: 2.8 ignores the new columns and the "approve" and "change"
links (an approval page does not exist in 2.8, and a "change" link is refused). A change of address waiting at
that moment is simply never finished.

### Independent review

Three separate reviews of the finished code, each by a reviewer who had not written it; each round fixed
before the next. The way a confirmed address is changed was redesigned twice on their findings.

- **High (first review):** reading an account (`GET /me`) could write an old copy of it back and undo a password
  or address changed a moment before; now reading never writes, and expired changes are cleared by one targeted
  statement. **High:** someone who learned the password could move the account to their own inbox, opening the
  link there. A first fix (an undo link mailed to the old address) did not hold up in the second review: after an
  undo the password was still known, and a password link sent before still worked; it also let an old inbox take
  an account back for a week after an honest move. It was replaced by **approval from the current inbox first**.
- **High (third review):** one click on the approval mail, or a mail scanner opening it, approved the change; now a
  page asks, and only a button acts. **High:** a password link mailed to the old inbox still worked for an hour
  after the change; now a finished change, or a new password, retires every link mailed before.
- **Medium:** a link could finish a request it was not made for (two requests at the same instant; or an earlier,
  approved request for the same address); a link now acts only on its own address, and a new request retires the
  links of the one before. "Your account" could show the wrong step; fixed with that.
- **Low:** addresses could be tested for "taken" without a limit (the minute is now counted first); the Privacy
  notice promised more than the code did (expired addresses, the address left in a cancelled change's links,
  a bounce report on deletion); messages after a refused link pointed the wrong way; comments described a design
  that no longer existed.

Known and kept: if two tabs of one browser share a session, one of them may be signed out when the other changes
the password at the very instant it polls (as with "Sign out everywhere else" in 2.8; it signs in again).

Checked and fine, among others: a link refused after it was claimed is rolled back with the request; the
password is checked before every other answer, and only a wrong one is counted; two accounts racing for one
address (the unique column decides); the `@Modifying` statements run in their own transaction from a read.

### Verification

- 471 tests, all passing on H2 and on PostgreSQL 16 (428 in 2.8). New: `AccountChangesTest` (unit) and
  `AccountSelfServiceTest` (end to end), which also run the two clean-up statements against each database.
- Deliberate bugs: 64, each breaking one rule of 2.9 (the approval skipped, a link acting on another address, a
  password link left working after a change, the minute counted too late, ...). The tests caught 63; the 64th
  (accepting the current address as the new one) changes nothing, because the next check refuses it too.
- Browser checks, 36: the offer on the board after a first mention ("Not now" remembered; turned on from an
  Android-sized phone); the approval page (shows the change, sends nothing until Approve; "This wasn't me" drops
  the change); the second link; Cancel; the password card (rule, mismatch, wrong current password, this device
  kept, the phone signed out, the notice); Your account at phone width; Help and Privacy. The 2.8 and 2.7.1
  browser checks pass again.
- Migration from a database made by 2.3.0 straight to version 7, on PostgreSQL.

## 2.8.0 - 2026-10-27

**Brief! reaches you.** One milestone, as agreed: a mention now reaches a member's phone or computer even
when Brief! is closed, and "Stay signed in" finally means it, so that tapping the notification opens Brief!
signed in. Until 2.7, every sign-in ended after 12 hours whatever the member chose, and signing out was
remembered only in the server's memory, which a Render restart forgot.

**Read "Before you deploy" below before pushing this to GitHub: one key pair to make, two Render variables.**

Spring Boot edition:

- **Sessions in the database** (migration `V6__sessions_and_push.sql`, `service/Sessions.java`). Every sign-in
  is a row; the login token names it ("sid"), and `JwtAuthenticationFilter` accepts the token only while the
  row exists and has not ended. Signing out deletes the row: permanent, after any restart.
  - `POST /login` with `"stay": true` (the "Stay signed in on this device" box): 30 days from the last use,
    renewed as it is used (written at most once an hour), at most a year in all. Without: 12 hours, as before.
  - `GET /sessions`: where the member is signed in ("Chrome on Windows", "Safari on iPhone"; the label only,
    never the full User-Agent). `DELETE /sessions/{id}`: sign one device out. `POST /sessions/sign-out-others`:
    every device but this one, and every token from before 2.8; this device gets a new token in `x-auth-token`.
  - A new password ("Forgot password?") and deleting the account end every session.
  - At most 20 sessions per member (the oldest go). A session that ends by itself stops counting at once; its
    row is deleted at the next sign-in on the board (at most hourly) or when a notification would go to it.
  - Signing out ends the session the server accepted for the request: an old token that "Sign out everywhere
    else" replaced cannot end the session that replaced it.
  - Tokens issued by 2.7 keep working after the deploy, until they expire (12 hours at most), so nobody is
    signed out by the upgrade. What only a session can do (notifications, "Sign out everywhere else") answers
    409 for them: sign in again.
- **Notifications for mentions** (Web Push: RFC 8030, 8291, 8292), with no new dependency: the encryption
  (`push/WebPushCrypto.java`, ECDH P-256 + HKDF + AES-128-GCM) and the signature (`push/Vapid.java`, ES256) use
  the JDK alone.
  - `GET /push/key`, `POST /push/subscription`, `POST /push/subscription/check`,
    `POST /push/subscription/deletion`, `POST /push/test` (once a minute).
  - A post, or an edit, that **newly** mentions a member sends "<name> mentioned you" and the first 140
    characters of the post to each of their devices, after the post is saved (`afterCommit`). Editing a typo
    alerts nobody twice; your own name alerts nobody; at most 10 notifications per member per 10 minutes.
  - Only a "Stay signed in" session can turn notifications on (409 otherwise), and only a session that has not
    ended receives them; the subscription of an ended session is deleted with it. A subscription belongs to the
    session that made it: signing that device out deletes it (on delete cascade). One the push service reports
    gone (404/410) is deleted.
  - A browser's subscription moves to another member only when the request carries the same auth secret, which
    only that browser knows: knowing someone's endpoint is not enough to take their notifications over.
  - At most 30 members notified per author per 10 minutes, so editing names in and out cannot flood the queue.
    The notifications for a post are prepared on the push thread, after the post is saved.
  - Endpoints are stored in one spelling (host in lower case, no `:443`).
  - Only the push services of Google, Mozilla, Apple and Microsoft are accepted as endpoints, over https, and
    redirects are not followed (`push/PushEndpoints.java`): the server POSTs to that URL, so anything else
    would be a server-side request forgery. A browser key that is not a point on the P-256 curve is refused.
  - Off unless `BRIEF_VAPID_PUBLIC_KEY` and `BRIEF_VAPID_PRIVATE_KEY` are both set. One without the other, or
    a pair that does not match, stops the start with a message saying which.
- `GET /health` reports `sessions` ("kept") and `push` ("on"/"off"). New start-up lines: "Push:" and "Sessions:".

Web app:

- **Notifications** card in Your account (on / off / test / blocked / iPhone: add to Home Screen first / sign
  in with "Stay signed in" first), and an offer on the Mentions page. While notifications are on, the page no
  longer shows its own desktop alert as well (known from the moment of signing in).
- Two tabs: when "Sign out everywhere else" gives one tab a new token, the others take it over instead of
  signing out. Signing out also drops this browser's subscription, so the next person on the device does not inherit it.
- **Where you're signed in** card in Your account: every device, "This device", Sign out, Sign out everywhere else.
- "Stay signed in on this device **for 30 days**".
- Service worker (`public/sw.js`): shows the notification (a newer one replaces the older), and a tap opens
  or focuses Brief! on Mentions. It opens only pages of this site, whatever a notification says.
- Help: Getting started step 6 and three FAQ entries (notifications, iPhone, how long you stay signed in / a
  lost phone). Privacy: two new rows (sign-ins, notifications) and the push services.

Web app files: `index-DHGFgW9f.js` and `index-BMrsFfYN.css` replace `index-wHQMRvRV.js` and `index-DqdTzKJY.css`.

### Before you deploy

1. Make the key pair, on your computer (Node is already installed for the web app):
   `npx web-push generate-vapid-keys`. It prints a Public Key and a Private Key. Keep the private key to
   yourself, like BRIEF_JWT_SECRET: never paste it into a chat, a file or a commit.
2. Render > brief > Environment: add `BRIEF_VAPID_PUBLIC_KEY` and `BRIEF_VAPID_PRIVATE_KEY` with those two
   values, then Save. (Render does not add new render.yaml variables to an existing service by itself.)
3. Push. The log must show `Migrating schema "public" to version "6 - sessions and push"`, then
   `Push: on. ...` and `Sessions: kept in the database. ...`.
4. Keep the pair: replacing it later makes every device turn notifications on again.

Pushing without step 2 is safe: everything else works, and the log says `Push: off`.

**Going back to 2.7 after 2.8 has run:** first change `BRIEF_JWT_SECRET` in Render (everyone signs in again).
2.7 does not know sessions, and would accept every "Stay signed in" token of 2.8 until its date, a year
ahead, including tokens that were signed out.

### Independent review

A separate review of the finished code, before release, found nothing critical. Fixed before release:

- **High:** a device whose 12-hour sign-in had ended (a shared computer, the tab closed without signing out)
  went on receiving the member's mentions, and could not be seen or signed out in "Where you're signed in".
  Now only live sessions receive notifications, the ended one is deleted when found, and notifications need
  "Stay signed in" (which also means a tap opens Brief! signed in).
- **Medium:** "Sign out everywhere else" signed this device's other tabs out, and with them its notifications;
  an old token could end the renewed session. Rolling back to 2.7 would revive signed-out tokens (note above).
  A member who learned another's endpoint could take their notifications over.
- **Low:** the page could alert as well as the notification until Mentions was opened; work after the commit
  could be lost; a notification link could point to another site; an author could fill the queue by editing
  names in and out; endpoints in two spellings; the FAQ did not name the one-year limit.

Checked and fine, among others: the encryption and the VAPID signature against the RFCs, every authorization
path of the new endpoints, the endpoint check against server-side request forgery (user info, trailing dots,
IDN and IPv6 hosts, redirects), transactions and bean wiring under real Spring, the entity types against V6.

### Verification

- 428 tests (277 unit, 151 end to end), all passing on H2 and on PostgreSQL 16. New: `SessionsTest`,
  `SessionsAndPushTest` (a stand-in push service inside the test receives what Brief! sends, and the test
  decrypts it as the browser would), `WebPushCryptoTest`, `VapidTest`, `PushEndpointsTest`,
  `PushNotificationsTest`, `DeviceLabelTest`, and new cases in the filter, token, mention and message tests.
- The encryption produces byte for byte what Mozilla's reference implementation (`http_ece` 1.2.0) produces
  from the same keys and salt (three vectors, in `WebPushCryptoTest`), and `http_ece` decrypts what it produces.
- Deliberate bugs: 42, each breaking one rule of 2.8 (a session not checked, an endpoint allowed too widely,
  a wrong byte in the encryption, a notification sent before the post is saved, ...). The tests caught 41; the
  42nd (marking a session as used on every request instead of once an hour) changes nothing a test can see,
  because the database statement keeps its own once-an-hour condition.
- Browser checks, 27: a stand-in push service verified every VAPID signature and decrypted every notification
  with `http_ece`; the service worker showed the notification; sessions listed, signed out one by one and
  everywhere else; a second tab of the same browser stays signed in; without "Stay signed in" the card explains
  instead of offering; turned off and signed out, nothing more is sent; the iPhone-in-a-tab explanation; phone width.
  The 2.7.1 and 2.7.0 browser checks pass again.
- Migration from a database made by 2.3.0 straight to version 6, on PostgreSQL.

## 2.7.1 - 2026-10-27

**Three small fixes from the first days of 2.7 in production.** Web app only: no server code, no migration,
no new Render variable. Nothing to set up in Resend or Render before pushing.

- **"We couldn't deliver your link" no longer shows "Sent again" under it.** If a member pressed "Send the
  link again" and Resend's bounce report arrived afterwards, the panel turned red but kept the green line
  from the earlier send, which read as a contradiction. Each line under the panel now belongs to the step it
  was written for (add an address / check your email / couldn't deliver) and disappears when the panel
  changes step (`components/EmailStatus.tsx`).
- **"I've opened it" is now "I've opened the link", and it always answers.** It asks the server whether the
  address is confirmed. When it is, the panel closes, as before. When it isn't yet, nothing used to change on
  screen, so the button looked broken; now it says "Not confirmed yet. Open the link in the mail we sent, then
  come back to this page: it updates by itself." It shows "Checking…" while it asks. The page still checks
  by itself whenever the tab comes back into view.
- **Invite people: "Make another link".** After "Create a link", a second link needed the page opened
  again (noted in 2.7.0 for 2.8). A "Make another link" button now sits next to "This link is shown only
  now." Each press makes a new, separate invitation; the earlier ones keep working until used or withdrawn.

Web app files: `index-BLTn_za-.js` and `index-DqdTzKJY.css` replace `index-DTDoO4CX.js` and `index-C6TIDFPY.css`.

## 2.7.0 - 2026-10-23

**Mail you can trust.** On October 21 a new member typed `lovepetschoice@` for `lovepetschoices@`. Gmail
refused the mail, Resend recorded a bounce and blocked the address, and Brief! went on saying "Check your
email" for a mail that would never arrive; "Send the link again" could not help. Brief! sent every mail it
was asked to; what it lacked was any way to learn that one had not arrived. 2.7 gives it one. As agreed, one
milestone: push notifications and longer sessions move to 2.8.

**Read "Before you deploy" below before pushing this to GitHub: one new Render variable, and one webhook
to add in Resend.**

Spring Boot edition:

- **`POST /webhooks/resend`.** Resend reports what happened to a mail after it left. Brief! acts on
  `email.bounced` (permanent bounces only; a temporary one may still arrive) and `email.suppressed`, for mail
  sent from its own domain, and acknowledges everything else, once per message. Each call must be
  signed with the webhook's secret (`BRIEF_RESEND_WEBHOOK_SECRET`, "whsec_...") and be at most five minutes
  old, as Svix, which delivers Resend's webhooks, specifies (`mail/ResendWebhookVerifier.java`, checked
  against the example in Svix's documentation). Without the secret the address answers 404.
- **Migration `V5__email_bounces.sql`:** one row per address that cannot receive mail: the address, what
  happened, the receiving server's reason, the date. Rows are deleted after 30 days, and at once when the
  address is confirmed after all or its account is deleted (`service/EmailBounces.java`).
- **For a day after a bounce** Brief! does not mail that address: `POST /email/verification`,
  `POST /accounts/{id}/email`, `POST /register` and `POST /invitations` answer **422**, and a password link is
  not sent (the answer to the form stays the same, as always). After a day one more try is allowed and clears
  the report; if it bounces again, Resend says so again. For 30 days `GET /me` reports `email_bounced`.
- **Invitations:** the owner's list says `bounced` for an invitation whose mail could not be delivered, and
  `taken` for one whose address is now a member's confirmed address (it can no longer create an account; one address,
  one account). Both can be withdrawn.
- **Confirmation and password links are used up in one database statement** (`AccountTokenRepository.claim`),
  as invitations have been since the review of 2.5.0: two clicks on one password link at the same moment set
  one password. Before, both could.
- The start-up log has a fifth line, `Bounces: ...`, and warns when mail is sent through Resend without the
  webhook secret.

Web app (both editions):

- **"We couldn't deliver your link"** takes the place of "Check your email" when the mail bounced: it names
  the address, says it may be mistyped, and opens the form for another one. "Send the link again" is not
  offered for a refused address. The page notices on its own within 15 seconds, as it already does for a
  confirmation made on another device.
- **Invite people:** "Bounced: check the address" in red, "Already a member", and Withdraw on both. Inviting
  an address that bounced says so. The list is read again on Refresh and every 15 seconds while the page is
  open, so a bounce shows up without leaving the page (until now the list was read once).
- **Create account:** an address that bounced recently is pointed out under the email field.
- **An old confirmation link** opened by a member whose address is already confirmed now says "Your email
  address is already confirmed. There is nothing more to do." (from the live test of October 20).
- **Help Center, FAQ:** "Brief! says it couldn't deliver my link" and "I was invited at an address that already
  has an account"; Getting started asks to type the address carefully.
- **Privacy notice:** a new row for addresses that mail could not be delivered to (kept 30 days), and Resend's
  line says it reports undeliverable mail. **Read the new row before deploying.**
- `docs/openapi.json` describes 2.7.0: 22 paths.

### Before you deploy

1. **In Resend:** Webhooks > Add Webhook. Endpoint URL `https://briefmessage.net/webhooks/resend`. Events:
   `email.bounced` and `email.suppressed`. Save, then copy its **signing secret**
   (it starts with `whsec_`). Never send it to anyone, me included.
2. **In Render** (brief > Environment): add `BRIEF_RESEND_WEBHOOK_SECRET` with that secret, and save. 2.6, still
   running, ignores it. (Render does not add variables from render.yaml to an existing service.)
3. **Push 2.7.0.** The log must show `Migrating schema "public" to version "5 - email bounces"` and the line
   `Bounces: Resend reports them to /webhooks/resend; ...`.
4. **Check the webhook in Resend:** its page shows the deliveries it made and the answer Brief! gave (200).
   Resend can also replay an event from there; a replayed bounce for an address in use shows up on that
   member's page.

If the variable is missing, Brief! learns of no bounce (as in 2.6), the log warns, and the webhook answers 404;
the rest of 2.7 works. A report Resend sends before 2.7 is live is answered 404 and sent again later: nothing is lost.

In your repository, after copying the zip over it: the web app's files are now `index-DTDoO4CX.js` and
`index-C6TIDFPY.css`. From `C:\Users\xiggy\Brief_v2.3.0\brief`:

```powershell
Get-ChildItem backend-spring\src\main\resources\public\assets, backend\src\main\resources\public\assets -Filter "index-*" |
  Where-Object { $_.Name -notin "index-DTDoO4CX.js", "index-C6TIDFPY.css" } | Remove-Item
```

Tests: 358 (was 333). 226 unit, 132 end-to-end. New: `EmailBounceTest` (the whole path from a
signed report to what the member and the owner see), `ResendWebhookVerifierTest`, `EmailBouncesTest`, and
in `StrictAuthTest` four simultaneous uses of one password link.

Verification status at release:
- **Not yet run with real Spring.** Expect `Tests run: 358`.
- Run on the stand-in for Spring: all 358 tests on H2 and on PostgreSQL 16. The signature check agrees with the
  example in Svix's documentation, which was not made with this code.
- 29 deliberate bugs put into the new code after the review (each 422, each status, the timestamp window, the
  signature comparison, the body limit, the replay check, the sender filter, the one-day and 30-day windows,
  the hourly purge, the once-only password link, ...): the tests caught all 29 (22 of 22 in the round before the
  review). The test of four simultaneous uses of one password link failed against the old code each of the
  five times it was run, and passed five times out of five against the new.
- Migration `V5` run on PostgreSQL over a database 2.3.0 had created (V3, V4 and V5 in turn).
- The web app in Chromium, on PostgreSQL with a webhook secret, the script playing Resend with signed reports:
  19 new checks (Mayayo's case end to end: the typo, the report, "We couldn't deliver your link" appearing on its
  own, the same typo refused, the right address, the already-confirmed message; the owner's Bounced and Already
  a member; sign-up with a bounced address; the Help and Privacy pages; a phone screen), and again the 33 checks
  of 2.5, the 17 of 2.6, the 56 of 2.3 and the 10 of a 2.3.0 server.

### Independent review

A separate reviewer read 2.7.0 before release. No critical or high findings; the signature check, the raw body,
the transactions around the new UPDATEs and the 422 placement were found sound. Fixed:

- **No way out of a mistaken report** (medium): an address reported by mistake (suppressed because of another
  sender on the same Resend account, say) would have blocked a member's confirmation and password mail for a
  month, with nobody able to undo it. Now the block lasts a day; after it one more try is allowed.
- **"Deleted after 30 days" was not kept** (medium): old reports were deleted only when a new one arrived. Now at
  most once an hour from the member's page, the owner's list and every report.
- **Spam complaints** blocked mail to the person who complained, including their own password link. No longer
  acted on; Resend suppresses such an address itself.
- **A huge unsigned body** was read into memory before the signature check (low-medium). Now the headers are
  checked first and the body is read only up to 256 KB (413 above).
- **Sender filter** used "contains", and accepted reports without a sender: now the exact domain of the address.
- **Replays** inside the five-minute window: each Svix message id is handled once.
- **"Already a member"** counted an address claimed but not confirmed: now only a confirmed one.
- The already-confirmed notice and the 422 messages were reworded to be right in every case.

Left as they are: 422 at sign-up tells that mail to an address was refused in the last day (it is shown only
after every other check passed); the owner's list makes two look-ups per invitation (fine for a small board);
a race between two first reports can put the address in Hibernate's error log line.

Known limits:
- Brief! learns of a bounce only through Resend's webhook. Mail written to the log (your computer) never
  bounces.
- A mailbox that is full or briefly down gives a temporary bounce, which Brief! ignores; if Resend gives up later,
  it reports nothing more.
- After "Create a link", making a second link still needs the page opened again (as in 2.5). For 2.8.
- Bounces of mail sent before 2.7 are not known (Mayayo's address, for one). Sign in as Mayayo and use
  "Use a different address" once.

## 2.6.0 - 2026-10-21

**A Help Center.** Plain, short pages that say what Brief! is and how to use it, for members and for visitors
who have not been invited yet. One milestone, as agreed: notifications to a closed app and longer sessions
move to 2.7.

Web app (both editions):

- **Help** in the rail, beside Privacy, opens `/help/index.html`: six articles in three groups.
  - **About Brief!:** *What Brief! is* (the 255-character rule and why it works) and *Who Brief! is for*
    (software teams, small businesses, project groups; and what Brief! is not for).
  - **Using Brief!:** *Getting started* (invitation, username and password, confirming the address, posting
    and mentions, signing in) and *Frequently asked questions*.
  - **Plans and billing:** *Pricing*: free during early access; paid plans announced at least 30 days
    ahead, and never charged without the member choosing a plan. *Refund policy*: nothing is charged
    today; terms for paid plans published before the first charge; a mistaken charge is refunded.
- Same look as the Terms and Privacy pages (`legal.css`), light and dark, readable on a phone. Every page
  ends with the support address and the way back.
- The pages describe only what Brief! does today. Private boards per team are named as planned, not as
  available.

Spring Boot edition: no change to the Java code or the API. Pages under `/help/` are public on a closed board,
like the Terms and Privacy pages. `docs/openapi.json` says 2.6.0.

### Before you deploy

Nothing to change in Render: no new variable. Copy the zip over your repository as before (robocopy), delete
the old web app files, test, commit and push. The web app's files are now `index-DcmQyTm0.js` and
`index-DOyME9Bf.css` (the style sheet is unchanged).

Tests: 333 (was 332). 215 unit, 118 end-to-end. New: `ClosedBoardTest.theHelpCenterIsPublicAndEveryArticleItListsExists`
opens the Help Center on a closed board and every article it lists.

Verification status at release:
- **Not yet run with real Spring.** Expect `Tests run: 333`.
- Run on the stand-in for Spring: all 333 tests on H2 and on PostgreSQL 16. Removing one article makes the new
  test fail, as it should.
- The web app in Chromium: 17 new checks (Help in the rail for visitors and members, every article complete,
  the way back, no sideways scrolling on a phone, dark mode, no script errors); the 33 checks of 2.5 (one now
  allows the extra link); the 56 checks of 2.3 (one now expects 2.6.0 in the API docs); and the 10 checks of
  the web app served by a 2.3.0 server.

Known limits:
- The articles are plain HTML files: changing one means a release. A Help Center you can edit without a release
  can come later, if the articles start changing often.
- No search. Six articles do not need one.

## 2.5.0 - 2026-10-16

**Joining becomes professional.** Tested on the live site, 2.4's shared invitation code showed its weakness:
a newcomer had no way to know it and nowhere to get it. 2.5 replaces it with **invitation links** that the
person who runs the board sends, by email or by hand. It also brings what a board needs before strangers
join: **deleting an account**, and **Terms** and **Privacy** pages. The Javalin edition's Java code is
unchanged; it receives the new web app build, which works with it as before.

**Read "Before you deploy" below before pushing this to GitHub.**

Spring Boot edition:

- **Invitations.** Migration `V4__invitations.sql` adds the table `invitation`. The board owner
  (`BRIEF_OWNER_USERNAME`) can:
  - mail one: `POST /invitations` sends `<BRIEF_PUBLIC_URL>/?invite=<secret>` ("AmbroLum invited you to
    Brief!"). The account created with it starts with that address **already confirmed**: no second mail;
  - make a link to pass on by text message or in person: `POST /invitations/link` (shown once). The
    newcomer then gives an address and confirms it as usual;
  - list what was sent (`GET /invitations`: waiting, joined as whom, expired) and withdraw an unused one
    (`DELETE /invitations/{id}`).
  An invitation works once, for 7 days (`BRIEF_INVITATION_DAYS`); inviting the same address again replaces
  the earlier link; at most 50 a day. As with the links of 2.4, only a SHA-256 hash of the secret is stored.
- **`POST /register` takes `"invitation"`** (the secret). On a closed board it is required (403 without, and
  five bad ones from an address lock it out for 15 minutes); with a mailed invitation the address is fixed.
  `POST /invitations/lookup` tells the web app who sent a link and to which address. The 2.4 field
  `invite_code` is ignored.
- **`BRIEF_BOARD=open|closed`** replaces "closed when `BRIEF_INVITE_CODE` is set". A server that still has
  `BRIEF_INVITE_CODE` and no `BRIEF_BOARD` stays **closed**, so the upgrade cannot open the board, and the
  start-up log asks for `BRIEF_BOARD=closed`. A new log line names the owner, and warns when a closed
  board has none, or when the name matches no account.
- **Deleting an account.** `POST /accounts/{id}/deletion` with the password deletes the account and every
  post it wrote (`service/AccountDeletionService.java`). Mentions, mailed links and sent invitations go with
  it through the database's foreign keys; the invitation it joined with, which holds its address, is deleted too. Wrong
  passwords answer 403 (not 401, which the web app reads as an ended session) and count with sign-ins. The
  board owner cannot delete theirs.
- `GET /me` reports `is_owner`.

Web app (both editions):

- **Invitation links** open "AmbroLum invited you to Brief!" with Create account ready: a mailed
  invitation shows its address, fixed and confirmed, so only a username and a password are asked. A used,
  withdrawn or expired link says so.
- **No more code field.** On a closed board without an invitation, Create account explains: "Brief! is
  invitation-only here. To join, ask the person who runs this board to invite you."
- **Invite people** (for the owner): by email, or a link with a Copy button; the list of what was sent,
  with Withdraw.
- **Check your email** (your idea from Resend's sign-up): while a new address waits for confirmation, a
  full step with "I've opened it", "Send the link again" and "Use a different address" takes the place of
  the post box.
- **Your account:** what Brief! keeps about you, and **Delete my account** (tick box and password).
- **Terms** and **Privacy** pages (`terms.html`, `privacy.html`), linked in the rail and on Create account.
  Plain drafts written for OneTechly, LLC; **read them before they go live**, they are not legal advice.
- `docs/openapi.json` describes 2.5.0: 21 paths.

Deployment files and documents:

- `render.yaml`: `BRIEF_BOARD=closed`, `BRIEF_OWNER_USERNAME` (to be set in the dashboard), no more
  `BRIEF_INVITE_CODE`. Its header and the README now say plainly that Render does **not** add a new variable
  to an existing service: the cause of the failed deploy of October 15.

Not in this release, moved to 2.6: push notifications to a closed app, longer sessions. Start-up time is
unchanged (still the free instance's tenth of a processor).

### Before you deploy

In Render, open the service **brief**, **Environment**, and in this order:

1. **Add** `BRIEF_BOARD` = `closed` and `BRIEF_OWNER_USERNAME` = `AmbroLum`. Save. (2.4, still running,
   ignores both.) **Do not delete `BRIEF_INVITE_CODE` yet**: without it, 2.4 would open the board.
2. **Push 2.5.0.** After the deploy the log must show `Board: closed. ...`, `Owner: AmbroLum. ...` and a
   WARN that `BRIEF_INVITE_CODE` is no longer used.
3. **Then delete** `BRIEF_INVITE_CODE` and save. After that restart the WARN is gone.

The owner can be changed later by changing `BRIEF_OWNER_USERNAME`. It must name an existing account: the
name in it can never be registered (see "Independent review"). Links the former owner handed out stop working.

In your repository: the new files come with the zip; nothing to rename this time. The web app's files are now
`index-C5wnKrKa.js` and `index-DOyME9Bf.css`; delete any other `index-*` file in the two `assets` folders.

Tests: 332 (was 303). 215 unit, 117 end-to-end.

### Independent review

Before release, a separate reviewer that had not seen how 2.5 was built read the code against a list:
joining without an invitation, using one twice, inviting or withdrawing as someone else, deleting someone
else's account, the database when an account goes, and whether the Terms and Privacy pages say what the code
does. Found and fixed:

- **High: one link passed on could admit several people.** `markUsed` read the invitation, checked it and
  saved it. Inside a transaction Hibernate answers that read from memory, so registrations sent at the same
  moment all saw "unused" and all joined. Now one `UPDATE ... where used_at is null and expires_at > now`
  (`InvitationRepository.claim`) does the check and the change together; the database lets one through.
  New test: six registrations with one link at the same instant admit one, and leave no other account. It
  failed against the old code every time it was run.
- **Medium: the owner's name could be taken.** With `BRIEF_OWNER_USERNAME` set before that account existed,
  on an open board, whoever registered the name first would have run the board. The name is now never free.
- **Medium: a deleted member's address stayed** in the invitation they joined with, and in the owner's list,
  though the Privacy notice says it goes. That invitation is now deleted with the account.
- **Low:** links from a former owner kept working after `BRIEF_OWNER_USERNAME` changed (now refused);
  invitations nobody used were kept forever (now deleted 30 days after they expire, and the Privacy notice
  says so); the Terms promised account deletion without the owner's exception; Create account blamed the
  username when an invited address had meanwhile found an account; an ended session on Your account said
  "That didn't work" instead of signing out.

Left as they are: an account being deleted while the same member posts at that instant can fail with "try
again" (409) and delete nothing; the Javalin edition serves the Terms page though its server cannot delete
accounts (it answers 404, which the web app explains).

Verification status at release:
- **Not yet run with real Spring.** 2.0.0 to 2.4.0 were written the same way and passed every test on their
  first real run (82, 133, 149, 207, 303). Expect `Tests run: 332`.
- Run on the stand-in for Spring (real JUnit 5, Mockito, Jackson, H2 and PostgreSQL 16 underneath): all 332
  tests, on H2 and again on PostgreSQL, also from a fresh unpack of the zip.
- `V4` run for real: on PostgreSQL 16 over a database 2.4.0 had created and filled, and on an H2 file taken
  from 2.4.0 to 2.5.0; each started a second time (nothing to do).
- The deployment rehearsed on PostgreSQL with Render's variables: first with the dashboard unchanged
  (`BRIEF_INVITE_CODE` still set, no `BRIEF_BOARD`, no owner): the board stayed closed, the old code was
  refused, a member signed in under 2.4 stayed signed in, and the log gave the two warnings. Then with
  `BRIEF_BOARD=closed` and the owner: an invitation mailed through a local stand-in for Resend, with the
  right sender, recipient, subject and a link to https://briefmessage.net; the invitee joined and posted at
  once; neither the key nor any secret appeared in the application's log. **No mail went through Resend.**
- The web app in Chromium: 33 new checks (invite-only page, Invite people, a mailed invitation, a link passed
  on with the Check your email step, withdrawing, the account page and deletion, Terms and Privacy, phone
  widths), the 56 checks written for 2.3 again, and 10 checks of the new web app served by a 2.3.0 server.
- 39 deliberate bugs in the new code: the tests caught 38. The one that slipped through (withdrawing an
  invitation someone else sent) showed a missing test; it is added and catches it.
- Found and fixed on the way: the "Members only" page still spoke of an invitation code; the list of sent
  invitations was indented; a unit test lacked a saved account.
- An independent review; see above. The stand-in now runs `@Transactional` methods in real database
  transactions (commit, or roll back on an exception), so that the test of simultaneous registrations means
  the same there as under Spring. The one `UPDATE` was also tried by hand on PostgreSQL 16 and H2: the second
  of two simultaneous transactions changed 0 rows.

Known limits:
- Only the board owner can invite. Letting members invite, and one owner for several boards, comes with
  private boards.
- A link passed on by hand can be used by whoever holds it, once; withdraw it if it went to the wrong place.
- Account deletion is immediate: there is no grace period and no export of one's posts yet.
- If Render keeps database backups (the paid plan does), deleted data leaves them only as they expire.

## 2.4.0 - 2026-10-11

**Accounts become real** (milestone M3a of the launch roadmap, version 3, section 3). An account has an
email address that is confirmed through a mailed link; a forgotten password is replaced through a mailed
link; a board can be closed, so that only invited people join and only members read. The Javalin edition's
Java code is unchanged; it receives the new web app build, which works with it as before.

**Read "Before you deploy" below before pushing this to GitHub.**

Spring Boot edition:

- **Email address on accounts.** Migration `V3__account_email_and_tokens.sql` adds `account.email` (unique,
  stored in lower case), `email_verified_at`, `token_version`, and the table `account_token`. In strict mode
  `POST /register` requires an `email`; in compat mode it is optional, and the original contract is
  untouched. One address, one account. `GET /accounts` still shows names only: an address is shown to its
  own account and to nobody else (`GET /me`).
- **Confirmation.** A link is mailed to the address: `<BRIEF_PUBLIC_URL>/?verify=<secret>`, good once, for
  24 hours. Until it is used the member can sign in and read, and gets 403 on `POST /messages` and
  `PATCH /messages/{id}`. `POST /email/verification` mails a new link (at most one per minute; the earlier
  link stops working); `POST /accounts/{id}/email` corrects an address that is not confirmed yet.
- **Accounts from before 2.4** have no address. They keep posting. They can add one, and then confirm it
  like everyone else.
- **Password reset.** `POST /password/forgot` answers 200 whatever the address, and mails a link
  (`/?reset=<secret>`, good once, for one hour) only to the confirmed address of an account.
  `POST /password/reset` stores the new password and ends every session of the account.
- **Only a hash of a link's secret is stored** (SHA-256 of 32 random bytes), as with passwords
  (`service/AccountTokens.java`). Opening a link does nothing by itself; the web app sends the secret with a
  POST, so a mail program that fetches links to check them does not use them up.
- **Ending sessions.** A login token now carries the account's "token generation" (claim `ver`), and the
  account row holds the current one (`token_version`). A reset adds one. The filter
  (`security/JwtAuthenticationFilter.java`) accepts a token only if the account still exists and the two
  numbers are equal: one look-up by primary key per request that carries a token. Tokens issued by 2.3
  count as generation 0, so members stay signed in across the upgrade.
- **Sending mail.** `mail/Mailer.java` has two implementations, chosen at start-up (`config/MailConfig.java`):
  `ResendMailer` posts to Resend's HTTPS API when `BRIEF_RESEND_API_KEY` is set (in the background, 20 second
  limit, never failing the member's request, never logging the key or the text of a mail); `LogMailer` writes
  the mail to the log when it is not. New settings: `BRIEF_RESEND_API_KEY`, `BRIEF_MAIL_FROM`,
  `BRIEF_PUBLIC_URL`. Links are built from `BRIEF_PUBLIC_URL`, never from the request's host name.
- **Closed board.** With `BRIEF_INVITE_CODE` set (8+ characters, strict mode only; anything else stops the
  start with a message): `POST /register` needs `"invite_code"` and answers 403 without it, before saying
  anything else about the request; five wrong codes from one address lock that address out for 15 minutes;
  every `GET` and `HEAD` of posts and members answers 401 without a token. The web app, `/health`, the API
  docs and the two mailed links stay public. `GET /health` reports `"board"` and `"email"`.
- **Fix: the rate limiter's clean-up** ran on every attempt once 10,000 keys were tracked, and looked at
  every key each time. It now runs at most once a minute. (Its test took 21 to 26 seconds; the whole suite
  now takes about that.)
- **`@DynamicUpdate` on `Account`:** an UPDATE names only the columns that changed, so confirming an address
  and replacing a password at the same moment cannot undo each other.
- The start-up log gained two lines, `Board: ...` and `Mail: ...`, and warns on Render when mails are only
  being logged.

Deployment files:

- **`render.yaml`: `autoDeployTrigger: checksPass`.** Render deploys a commit only after every job of the
  GitHub workflow has passed for it. Until now every push went live at once.
- `render.yaml` sets `BRIEF_PUBLIC_URL` and `BRIEF_MAIL_FROM`, and names `BRIEF_RESEND_API_KEY` and
  `BRIEF_INVITE_CODE` as secrets to be typed into the dashboard (`sync: false`).
- **Fix: `.gitignore` ignores every `h2` folder** and every `*.mv.db` file. 2.3.0 ignored only the two inside
  the backends, and a database made by starting the jar from the top folder was committed by accident.
- **The web app's folder is now `frontend-spring`** (was `frontend`), next to `backend-spring`. The CI job,
  `.dockerignore`, the build script and the documents follow.

Web app (both editions):

- **Create account** asks for an email address, and on a closed board for the invitation code first, when
  the server says so in `/health`. Against the Javalin edition or an older server the form is as before.
- **A panel above the composer** says when an address is waiting to be confirmed, with "Send the link
  again" and "Use a different address"; the composer is switched off until then. Members from before 2.4
  are asked for an address there and can put it off ("Not now").
- **Forgot password?** on the sign-in form, and a "Choose a new password" form opened by the mailed link.
- **Mailed links**: the secret is taken out of the address bar as soon as the page has read it.
- **Closed board:** a visitor sees "Members only" and a sign-in form, and the page asks the server for no
  posts and no member list. Every read now carries the login token.
- **A session that ended** (expired, or the password was replaced elsewhere) is noticed on the next
  refresh, not at the next attempt to post.
- **Fix: one message for passwords that differ.** The form showed two at once, one under the field and one
  above the button. Now the line under the field is the message. The same goes for every other field: a
  problem is reported under the field it is about, where the cursor is put.
- **"Also from OneTechly: PixelPerfect, a screenshot API for developers."** One line under "API docs", for
  visitors who are not signed in.
- `docs/openapi.json` describes 2.4.0: six new endpoints, 16 paths in all.

Not in this release, moved to 2.5 (see the roadmap): a bot check at registration (the invitation code does
that job on a closed board), deleting an account, Terms and Privacy pages, push notifications, longer
sessions. **Start-up time is unchanged on purpose:** the two minutes measured on Render's free instance are
the processor (a tenth of a core), and the changes that might help (a different JIT setting, an unpacked
jar) could not be measured here; one of them would slow password hashing down. The remedy that is known to
work is the paid instance.

### Before you deploy

`render.yaml` cannot give an existing service its two secrets. In Render, open the service **brief**,
**Environment**, and add them **before** you push 2.4.0:

1. `BRIEF_INVITE_CODE`: a phrase of your own, 8 characters or more. This closes the board.
2. `BRIEF_RESEND_API_KEY`: the key from your Resend account, after `briefmessage.net` is verified there.

Saving them restarts 2.3.0, which ignores both. Then push. After the deploy the log must show
`Board: closed. ...` and `Mail: sent through Resend, from Brief! <hello@briefmessage.net>. ...`.

If the code is missing, 2.4.0 runs as an **open** board, as 2.3.0 does today. If the key is missing, mails
are written to Render's log and nobody receives one: a new member, and any member who adds an address,
then cannot post until the link is taken from the log.

In your copy of the repository, the old `frontend` folder has to go: `git mv frontend frontend-spring`
before unpacking, or `git rm -r frontend` after.

Tests: 303 (was 207). 196 unit, 107 end-to-end.

Verification status at release:
- **Not yet run with real Spring** - the usual limit of the build environment, which cannot download
  Spring, Hibernate or Flyway. 2.0.0 to 2.3.0 were written the same way and passed 82 of 82, 133 of 133,
  149 of 149 and 207 of 207 on the first real run.
- Run on a stand-in for Spring (real JUnit 5, Mockito, Jackson, H2 and PostgreSQL underneath): all 303
  tests, on H2 and again on PostgreSQL 16. The stand-in was first given the unchanged 2.3.0 code: 207 of
  207, the result of the real stack.
- Run for real there: `V3` on H2 and on PostgreSQL 16, on databases that 2.3.0 had created and filled
  (accounts and posts kept, old accounts without an address, a second start finds nothing to do), and on
  an H2 file taken through 2.2.0, 2.3.0 and 2.4.0 in turn.
- The deployment was rehearsed on PostgreSQL with only the variables `render.yaml` sets: once with the two
  secrets missing (the board is open, mails go to the log, the log says so), once with them set (closed
  board, a token issued by 2.3.0 still works, the request to the mail service has the right address, key
  header and fields, and neither the key nor a link appears in the application's log), a redeploy, and two
  mistakes in the dashboard that must stop the start (a key without a sender, a code of five characters).
  The mail service was played by a small server on the same machine. **No mail was sent through Resend.**
- The web app in Chromium: 79 checks of what is new (on a database made by 2.3.0 and upgraded, and on a
  closed board), the 56 checks written for 2.3.0 again, and 10 checks of the 2.4 web app served by a 2.3.0
  server.
- 104 deliberate bugs were put into the new code, one at a time. The first pass caught 96 of 103. Of the
  seven that slipped through, six showed a missing test (now added: an edit while waiting for confirmation,
  the separate counters for codes and password links, single forbidden characters in an address, a changed
  address losing its confirmation, the unique hash of a link) and one showed a check written twice (now
  written once). The run was then repeated in full on the final code: 104 of 104 caught. The unchanged
  code, run three times while the machine was as busy as during that run, passed each time, so a slow
  machine alone does not count as "caught".
- **Not done this time: the review by a second, independent reviewer** that 2.3.0 had. The review of this
  release against the framework's behaviour is my own reading.
- Defects found by the verification above, all fixed in this release:
  - The web app did not send the login token when reading. On a closed board a member who had just signed
    in was shown nothing and signed out again. Found by the browser checks; the API tests could not see it,
    because the API was right.
  - Sessions were first ended by time ("tokens older than the reset are refused"). A login being checked at
    the moment of the reset could get a token that passed. Replaced by the token generation number.
  - `HEAD` requests were not covered by the closed board's rules.
  - Two overlapping changes to one account could undo each other (hence `@DynamicUpdate`).
  - A message at the foot of the taller Create account form was outside the screen.
  - The tests would have used a mail key or an invitation code found in the machine's environment. They
    now set both to empty themselves.
- Unverified until `.\mvnw.cmd test` runs: everything inside real Spring Boot, in particular the new
  Spring Security rules for the closed board, Hibernate `validate` against V3, `@DynamicUpdate`, the three
  new derived queries, the transactions around registering and the links, and the 107 end-to-end tests.
  Expect `Tests run: 303`.
- Unverified until tried: `docker build`; the first real mail through Resend (the sender's domain must be
  verified there first); `autoDeployTrigger: checksPass` on your Render service.

Known limits:
- A confirmed email address cannot be changed yet, and an address cannot be removed.
- An account without a confirmed address cannot recover a forgotten password.
- Someone who registers with another person's address holds that address until it is corrected: the real
  owner cannot register with it meanwhile. On a closed board only invited people can do that.
- On an open board, `POST /register` answers 400 for an address that already has an account, which tells
  the asker that it does. The forgot-password form does not tell.
- A member from before 2.4 who adds an address cannot post until it is confirmed, and cannot take the
  address back out.
- Mentions are not mailed. Rate-limit counts and signed-out tokens are still in one server's memory.

## 2.3.0 - 2026-10-09

**The deployable build** (milestone M1 of the launch roadmap). Until now Brief! ran on one computer with an
H2 file. This version can run on a host: PostgreSQL, versioned migrations, a Docker image, a Render
blueprint. It also brings the web app features asked for on October 8. The Javalin edition's Java code is
unchanged; it receives the new web app build, which works with it as before.

Spring Boot edition:

- **PostgreSQL.** New driver and a `postgres` profile for a local PostgreSQL. On a host that provides a
  `DATABASE_URL` connection string (Render), `config/DatabaseUrl.java` turns it into the JDBC settings
  before Spring starts; nothing else has to be configured.
- **Flyway migrations replace `ddl-auto=update`.** The schema is now created and changed by numbered SQL
  files in `src/main/resources/db/migration`, written in the SQL that H2 and PostgreSQL share. Hibernate is
  set to `validate`: it checks the tables against the entities at start-up and changes nothing.
  - `V1__baseline_schema.sql`: the three tables as 2.2.0 had them.
  - `V2__foreign_keys_and_username_key.sql`: everything below that touches the database.
  - A database made by 2.2 or earlier is accepted as "already at version 1" (`baseline-on-migrate`), and
    V2 is applied to it. **Keep a copy of your `h2` folder before the first start.**
- **Foreign keys.** A post must have an author; a mention must have its post and its member. Mention rows
  are removed with their post by the database itself (`on delete cascade`). New index
  `idx_message_author (posted_by, message_id)` for "posts by one member".
- **Usernames are one name whatever their capitals.** New unique column `account.username_key` (the name
  in lower case). Registering `MAYA` when `maya` exists answers 400; signing in works with any capitals and
  answers with the name as registered. If an old database holds two names that differ only in capitals,
  the older account keeps the name and the newer one signs in as `name#id` (see the comment in V2).
- **Username rule in strict mode:** 3 to 30 letters, digits, dots, dashes or underscores
  (`security/UsernamePolicy.java`). The web app already applied it; the API now does too.
- **Mentions a page at a time.** `GET /accounts/{id}/mentions?limit=20&before=<id>` answers newest first
  with an `X-Has-More` header, exactly like `/messages`. Without parameters the answer is unchanged.
- **The visitor's address behind a proxy.** `security/ClientAddress.java` reads it from the header named
  in `BRIEF_CLIENT_IP_HEADER` (`CF-Connecting-IP` on Render), so the login rate limit counts by visitor,
  not by proxy. `X-Forwarded-For` is deliberately not trusted. An IPv6 address is counted together with
  the rest of its /64 block (`security/AddressGroup.java`), so a new address per guess does not help.
- **The login rate limiter cannot be made to remember without bound:** a key holds at most 64 characters of
  the username, and beyond 50,000 tracked keys it starts again.
- **The web app's files are cached.** `/assets/**` (fingerprinted file names) is served with
  `Cache-Control: max-age=31536000, public, immutable` (`config/WebConfig.java`). `index.html` and every
  API answer stay `no-store`.
- **The character with code 0 is refused** in post text and new usernames (400), and is an ordinary failed
  login (401). H2 would store it; PostgreSQL cannot, and would have answered 409.
- **The log names the database in use** at start-up (`config/StartupReport.java`), and warns if a
  deployment on Render is running on the H2 file.
- `MySQL` stays as a study profile only: Flyway off, tables from Hibernate, never run.

Deployment files:

- `Dockerfile` (two stages: Maven build, then a Java 17 runtime image; not root), `.dockerignore`.
- `render.yaml`: one web service built from the Dockerfile, one PostgreSQL 16 database, a generated
  token-signing key, health check on `/health`.
- `backend-spring/docker-compose.yml`: PostgreSQL for running, PostgreSQL for tests, MySQL.
- CI: the Spring Boot suite also runs against PostgreSQL 16, and the Docker image is built and started.

Web app (both editions):

- **Addresses without `https://` are links.** `pixelperfectapi.net` in a post is clickable. A bare name is
  linked only if it ends in a common ending, so `report.pdf`, `Node.js` and `joe@example.com` are not.
  An address with a user part (`https://bank.example@elsewhere.example`) is never linked.
- **Install Brief! on this device.** A web app manifest, icons and a small service worker
  (`frontend/public/sw.js`). On Chrome, Edge and Android a line under "API docs" opens the browser's install
  dialog; on iPhone and iPad it says which two taps to use. The installed app opens in its own window, shows
  the unread count on its icon where the system supports that, and still opens without a connection (posts
  need the connection). Needs HTTPS or `localhost`.
- **Stay signed in on this device.** A tick box on the sign-in form keeps the session after the tab or the
  app is closed. Off by default in a browser tab, on by default in the installed app.
- **Mentions load 20 at a time**, with "Show older mentions"; the badge reads `20+` when there are more.
- The "available / already taken" line under Username ignores capitals, as the server now does.
- When the server cannot be reached, the message says whether you are offline or the server is starting.

Tests: 207 (was 149). 128 unit, 79 end-to-end.

Verification status at release:
- **Not yet run with real Spring** - the usual limit of the build environment, which cannot download
  Spring, Hibernate or Flyway. 2.0.0, 2.1.0 and 2.2.0 were written the same way and passed 82 of 82,
  133 of 133 and 149 of 149 on the first real run.
- Run for real there: both migration files on **H2 2.2.220 and PostgreSQL 16.15**, for an empty database,
  a database shaped like 2.2 (with duplicate names and orphan rows put in on purpose) and one shaped like
  2.1; the web app in Chromium; the service worker.
- Run on a stand-in for Spring (real JUnit 5, Mockito, Jackson, H2 and PostgreSQL underneath): all 207
  tests, on H2 and again on PostgreSQL 16; an upgrade of a 2.2.0 database file; a start with only the
  variables `render.yaml` sets, and a restart on the same database. First that stand-in was given the
  unchanged 2.2.0 code: 149 of 149, the result of the real stack.
- 62 deliberate bugs were put into the code, one at a time: the tests caught 62 of 62.
- An independent review against the real Flyway, Hibernate, Spring and Spring Security sources found no
  blocker and eleven smaller points; all that concern the code are fixed in this release (IPv6 addresses
  counted by block, a database that is not Brief!'s is never adopted on PostgreSQL, the start-up line
  about the database, a sturdier service worker, the character with code 0, misleading links).
- One defect was found by reading Flyway's source and would have failed on the first real run: a test
  named Flyway's history table without the double quotes H2 needs. Fixed.
- Unverified until `.\mvnw.cmd test` runs: Flyway and Hibernate `validate` inside real Spring Boot; the two
  new derived queries; the 79 end-to-end tests. Expect `Tests run: 207`.
- Unverified until tried: `docker build` (images cannot be pulled there); the deployment on Render; the
  header Render really sends (`render.yaml` assumes `CF-Connecting-IP`; one sign-in with DEBUG logging
  shows it).

Known limits:
- Rate-limit counts and signed-out tokens are still in one server's memory.
- Alerts still need Brief! to be open. Push notifications to a closed app are the next step for the
  installed app and need a small server part.
- A username with a dot that is also a web address (`maya.co`) is drawn as a link, not as a mention.
- The Docker image serves the web app build that is committed in `backend-spring/src/main/resources/public`.

## 2.2.0 - 2026-10-06

From this version on, development continues on the Spring Boot edition only. The Javalin edition stays in
the project, frozen at 1.1.0, as the reference to compare against.

- **Mentions in their own table** (Spring Boot edition). New `mention` table with one row per
  (message, mentioned member), written when a post is created or edited and removed when it is deleted,
  all in the same transaction as the post. `GET /accounts/{id}/mentions` is now a look-up through an
  index instead of a search through every post. Before, the cost of that request grew with the number of
  posts, and the web app sends it every 15 seconds for every signed-in member.
  - New: `entity/Mention.java`, `repository/MentionRepository.java`, `service/MentionBackfill.java`.
  - `MessageService` create, edit and delete are now `@Transactional`.
  - Posts written before 2.2 are indexed automatically the first time the new version starts.
  - Behaviour change: who a post mentions is decided when it is written. A name typed before that member
    registered does not become a mention afterwards.
- **Create account form redesigned** (web app, both editions, desktop and phone): a Confirm password
  field with a live "match" line; a Show / Hide button for the passwords; the username rule shown under
  the field, with "taken" or "available" as you type; the cursor jumps to the field that needs fixing; an
  error message disappears as soon as you change the input. Sign in is unchanged.
- Tests: 149 (was 133). 86 unit, 63 end-to-end.

Verification status at release:
- **Not yet run with real Spring** - the usual limit of the build environment. 2.0.0 and 2.1.0 were written
  the same way and passed 82 of 82 and 133 of 133 on the first real run.
- Checked there: every file compiles against stand-ins; the 86 unit tests pass; 177 simulated requests pass
  through the real filter, URL rules, controllers and services in both modes, with an in-memory mention
  table that enforces the unique constraint; eight deliberate bugs were each caught by the tests; an
  independent review against the real Hibernate, Spring Data and Mockito sources (its findings are fixed:
  case folding done by the database on both sides, a 409 for a constraint collision, a start-up backfill
  that cannot stop the application); the web app passed 58 browser checks (33 for the new form, 25 carried over).
- Unverified until `.\mvnw.cmd test` runs: the new JPQL query, the table and index creation, the
  transactions, and the 63 end-to-end tests. Expect `Tests run: 149`.

Known limits:
- Finding the mentioned members compares the text with every username: one query per post, done by the
  database. Fine for many thousands of members; beyond that, count only names written with `@`.
- `GET /accounts/{id}/mentions` still returns all of a member's mentions at once. It needs paging next.
- Usernames that differ only in capitals ("Maya", "maya") can both register, and both are mentioned by
  either spelling.

## 2.1.0 - 2026-10-05

**Hardening of the Spring Boot edition.** The four items left out of 2.0.0. The Javalin edition's Java
code is unchanged; it receives the new web app build, which works with it as before.

- **Spring Security.** Every request now passes through a security filter chain (`config/SecurityConfig.java`)
  before it reaches a controller. Stateless (no server session), CSRF off (no cookies), Spring's own
  `/logout` handler off so the application's stays in charge, and bare status codes for 401 and 403 so
  error bodies stay empty. In strict mode `POST /messages`, `PATCH /messages/*` and `DELETE /messages/*`
  need a signed-in caller; everything else stays public.
- **JWT.** The login token is now a signed JSON Web Token (HMAC-SHA256) made and checked by
  `security/JwtService.java`, replacing the in-memory `SessionService`. `JwtAuthenticationFilter` reads it
  on each request. Still sent in `X-Auth-Token` and returned as `Authorization: Bearer`, so clients do not
  change. Sign-out works through a list of revoked token ids.
- **Paging.** `GET /messages` and `GET /accounts/{id}/messages` accept `limit` (1-100) and `before`
  (a message id) and then answer newest first with an `X-Has-More` header. Without the parameters the
  response is exactly what it was. The web app loads ten posts at a time with a "Show older posts" button.
- **Login rate limit** (strict mode). Five attempts without a success for one username from one address,
  then `429` with `Retry-After` for 15 minutes. Attempts are counted before the password is checked, so
  guesses sent at the same instant cannot all get through.
- **Stronger passwords** (strict mode, new registrations only). At least 8 characters with a letter and
  a digit, and not the username. Existing accounts keep their passwords. `GET /health` now also reports
  `password_policy` so the web app shows the right hint.
- Web app: paging, the lock-out message, and the password hint and check. It detects a server that does
  not page (the Javalin edition) and shows the whole list there, as before.
- Tests: 133 (was 82). 76 unit, 57 end-to-end.
- API docs updated (still 13 operations; new parameters, headers and status codes).

Behaviour changes to know about:
- Members must choose a strong password when registering on the Spring Boot edition. `password` is no
  longer accepted there; `secret12` is.
- In strict mode a write without a valid token is refused with 401 before the body is looked at. In 2.0 a
  request that was both unauthenticated and malformed got 400.
- Every member is signed out when the server restarts, unless `BRIEF_JWT_SECRET` is set.

Verification: **run by the author on 2026-10-06: `Tests run: 133, Failures: 0, Errors: 0, Skipped: 0`** on
Spring Boot 3.3.5, Spring Security 6.3.4, Hibernate 6.5.3, Tomcat 10.1.31 and Java 17.0.11.

Verification status at release (kept for the record):
- **Not yet compiled or run with real Spring Security** - it could not be downloaded in the build environment.
  2.0.0 was written the same way and passed 82 of 82 on the first real run.
- Checked there: every file compiles against stand-ins written from the real Spring Security 6.3.4,
  Spring Boot 3.3.5 and Spring Data 3.3.5 sources; the 76 unit tests pass (the JWT, rate-limit, password
  and paging logic is plain Java and ran for real); 145 checks send simulated requests through the real
  filter, the real URL rules, controllers and services in both modes; nine deliberate bugs were each
  caught by the tests; an independent line-by-line review against the real sources found no compile,
  start-up or test failure; the web app passed 25 browser checks against a stand-in server in both editions.
- Unverified until `.\mvnw.cmd test` runs: the Spring Security wiring itself, the generated paging
  queries, and the 57 end-to-end tests. Expect `Tests run: 133`.

Known limits:
- The rate-limit counts and the revoked-token list are in memory: lost on restart, not shared between servers.
- Behind a reverse proxy every caller has the proxy's address unless forwarded headers are switched on.
- Spring Security sends `Cache-Control: no-store` on every response, so the browser re-downloads the web
  app's files on each visit. Unnoticeable locally; a deployment would let static files be cached.
- Still to do: Flyway migrations with a foreign key from message to account; springdoc-openapi; MySQL
  profile still untested.

## 2.0.0 - 2026-10-05

**Spring Boot edition.** A second backend, `backend-spring/`, that serves the same API on
Spring Boot 3.3, Spring Web, Spring Data JPA (Hibernate) and Bean Validation. The Javalin edition
in `backend/` is unchanged and stays for comparison (`docs/EDITIONS.md`).

- Entities (`@Entity`) and repositories (interfaces - Spring Data generates the SQL) replace the DAOs.
- Bean Validation (`@NotBlank`, `@Size`, `@Valid`) replaces the hand-written length and blank checks.
- Services throw exceptions; one `@RestControllerAdvice` turns them into status codes with empty bodies.
- H2 by default; MySQL with `--spring.profiles.active=mysql` (a `docker-compose.yml` is included).
- 82 tests: 41 unit (JUnit 5, Mockito) and 41 end-to-end (`@SpringBootTest`), the same end-to-end cases
  as the Javalin edition plus one that checks the web app is served.
- `npm run build` now copies the web app into both backends.
- New: `.github/workflows/ci.yml` runs both test suites and the web build on GitHub.

Verification: written without access to Spring in the build environment, then **run by the author on
2026-10-05: `Tests run: 82, Failures: 0, Errors: 0, Skipped: 0`** on Spring Boot 3.3.5, Hibernate 6.5.3,
Tomcat 10.1.31 and Java 17.0.11. `mvnw package` and the web build also succeeded. The MySQL profile is untested.

Deliberately not in 2.0.0 (one change at a time): Spring Security with JWT (the in-memory token service is
kept), pagination, login rate limiting, a stronger password rule, database migrations (Flyway), a foreign key
from message to account. Planned for 2.1.

## 1.1.0 - 2026-10-04

New features, so a new version number.

- **Clickable links.** Web addresses in posts open in a new tab (`rel="noopener noreferrer nofollow"`).
  Only http and https addresses are linked; trailing punctuation and surrounding quotes are left out.
- **Mentions.** New endpoint `GET /accounts/{id}/mentions` and `MentionService`: posts by other people that
  contain a member's username as a whole word. In the app: a Mentions view, an unread count on the button
  and in the tab title, an on-screen message, optional desktop notifications, and highlighted names.
- **Auto-refresh.** The feed and mentions are re-read every 15 seconds.
- Tests: 79 (was 67). 10 new unit tests for the mention rule, 2 new end-to-end tests for the endpoint.
  **Run by the author on 2026-10-06: `Tests run: 79, Failures: 0, Errors: 0, Skipped: 0`.** This is the
  final version of the Javalin edition.
- API docs: 13 operations.
- Roadmap: the "hardening" items planned for 1.1 (pagination, login rate limit, stronger passwords, CI)
  are not done and move to 1.2 or into the Spring Boot edition (2.0).

## 1.0.2, revision C - 2026-10-03

- **Fixed:** the server status dot was grey when online and when offline. Revision B's stylesheet edit
  had overwritten the two rules that colour it. It is green when online and red when offline again.
- Java target raised from 11 to 17 (`maven.compiler.release`), matching the installed JDK. This removes
  the two "JavaSE-11" warnings in VS Code and the "system modules path" warning from Maven.
- README: how to open the app on a phone.
- OTSR v3 added: first recorded run of the full test suite (67 of 67 passed).

## 1.0.2, revision B - 2026-10-03

The version number stays at 1.0.2 at the author's request.

- The product is now written **Brief!** (wordmark, browser tab title, startup message).
- New API documentation page (Swagger UI) at `/docs/index.html`, with an "API docs" link in the app.
  The description is `frontend/public/docs/openapi.json`. Swagger UI is self-hosted, no CDN.
- OTSR v2 added to `docs/`.
- Java: one text change (the startup message in `Main.java`). No logic changes.

## 1.0.2 - 2026-10-03

- Frontend is TypeScript again (`.ts` / `.tsx`), the same code as 1.0.0. The 1.0.1 JavaScript
  conversion is withdrawn: the job this project supports lists TypeScript, and the editor errors
  that prompted the conversion were caused by a missing `npm install`, not by TypeScript.
- Keeps the Maven Wrapper and the README changes from 1.0.1.
- New `npm run typecheck` script.
- No changes to Java source.

## 1.0.1 - 2026-10-03

- Frontend converted from TypeScript (`.ts` / `.tsx`) to plain JavaScript (`.js` / `.jsx`), matching the
  PixelPerfect codebase. Behavior and design are unchanged. `tsconfig.json` and the TypeScript
  dependencies are gone; `npm run build` is now just `vite build`.
- Added the Maven Wrapper (`backend/mvnw`, `backend/mvnw.cmd`, `backend/.mvn/`), so the backend builds
  and tests without a separate Maven install.
- README: Windows commands, and the `npm install` step called out.
- No changes to Java source.

## 1.0.0 - 2026-10-03

- First full-stack release. See `docs/Brief_OTSR_v1_October2026.pdf`.
