# Brief! 3.1.0 - stage 2 of the three-stage test: deliberate bug injection.
#
# Plants one bug at a time in the 3.0.0 code, runs the tests that guard boards, and records
# whether they caught it (a test failed) or missed it (everything passed). The file is put back
# exactly as it was after each run, also if the script is stopped with Ctrl+C.
#
# Run from backend-spring, on a clean working copy:
#     powershell -ExecutionPolicy Bypass -File tools\plant-bugs-3.1.0.ps1
#
# It takes about 35 to 50 minutes: one baseline run, then one run per planted bug (28 of them).
# The script changes nothing in Git; "git status" afterwards should show no change in src/.

$ErrorActionPreference = "Stop"
$tests = "OwnBoardsTest,BoardIsolationTest,MigrationV9Test,ContractTest,MessageServiceTest,MentionServiceTest,AccountServiceTest,InvitationServiceTest,PushNotificationsTest"
$main = "src\main\java\net\onetechly\brief"

# Each bug: a name, the file, one exact line fragment to find (it must occur once), and what replaces it.
$bugs = @(
    # ---- 3.1.0: boards of their own ----
    @("Board header ignored",                       "$main\security\CurrentBoard.java", "Integer chosen = chosenBoard();", "Integer chosen = null;"),
    @("Header may name any board",                  "$main\security\CurrentBoard.java", "if (!members.existsByBoardIdAndAccountId(chosen, callerId)) {", "if (false) {"),
    @("Everyone runs every created board",          "$main\security\BoardOwnership.java", ".map(board -> account.getAccountId().equals(board.getOwnerId()))", ".map(board -> true)"),
    @("Creator not put on the new board",           "$main\service\BoardService.java", "members.save(new BoardMember(saved.getBoardId(), accountId, now));", "// (planted bug: no membership)"),
    @("No limit on boards per member",              "$main\service\BoardService.java", "if (boards.countByOwnerId(accountId) >= MAX_OWNED) {", "if (false) {"),
    @("Control characters in a name",               "$main\service\BoardService.java", "return Character.isISOControl(codePoint) || isBidiControl(codePoint);", "return isBidiControl(codePoint);"),
    @("Direction-reversing characters in a name",   "$main\service\BoardService.java", "return Character.isISOControl(codePoint) || isBidiControl(codePoint);", "return Character.isISOControl(codePoint);"),
    @("Unconfirmed member creates a board",         "$main\controller\BoardController.java", "emailService.requireMayPost(caller);", "// (planted bug: no check)"),
    @("The last board can be left",                 "$main\service\BoardService.java", "if (members.findByAccountIdOrderByBoardIdAsc(accountId).size() <= 1) {", "if (false) {"),
    @("Posts stay on a board left",                 "$main\service\BoardService.java", "            messages.deleteAll(posts);", "            // (planted bug: posts kept)"),
    @("Board not handed over",                      "$main\service\BoardService.java", "board.setOwnerId(next.get().getAccountId());", "// (planted bug: not handed over)"),
    @("A board nobody is on is kept",               "$main\service\BoardService.java", "boards.delete(board); // the database", "// (planted bug: kept) // the database"),
    @("Deleting an account hands nothing over",     "$main\service\AccountDeletionService.java", "boardService.ownerLeaves(board, accountId);", "// (planted bug: nothing handed over)"),
    @("Mailed invitation accepted from any inbox",  "$main\service\InvitationService.java", "if (invitation.getEmail() != null && !isConfirmedAddressOf(caller, invitation.getEmail())) {", "if (false) {"),
    @("Accepted invitation not used up",            "$main\service\InvitationService.java", "        markUsed(invitation, callerId);", "        // (planted bug: not used up)"),
    @("Existing account refused on any board",      "$main\service\InvitationService.java", "if (existing.isPresent() && members.existsByBoardIdAndAccountId(boardId, existing.get().getAccountId())) {", "if (existing.isPresent()) {"),
    @("Invitation usable whoever sent it",          "$main\service\InvitationService.java", ".filter(inviter -> ownership.isOwner(found.getBoardId(), inviter)).isPresent());", ".filter(inviter -> true).isPresent());"),
    @("Unconfirmed account told to sign in",        "$main\service\InvitationService.java", "boolean hasAccount = existing.filter(Account::isEmailVerified).isPresent();", "boolean hasAccount = existing.isPresent();"),
    @("Mail never says sign in",                    "$main\service\InvitationService.java", "mailedBoardName(boardId), hasAccount, secret", "mailedBoardName(boardId), false, secret"),
    @("Created boards get the large allowance",     "$main\service\InvitationService.java", "int limit = boardId == Board.FIRST ? DAILY_LIMIT : CREATED_BOARD_DAILY_LIMIT;", "int limit = DAILY_LIMIT;"),
    @("is_owner about board 1 only",                "$main\controller\AccountEmailController.java", "return profile.withOwner(owner);", "return profile;"),
    @("Notification ignores the board",             "$main\service\PushNotifications.java", 'return boardId == null ? MENTIONS_URL : "/?board=" + boardId + MENTIONS_URL.substring(1);', "return MENTIONS_URL;"),
    @("V9: posts without a board accepted",         "src\main\resources\db\migration\V9__board_owners.sql", "alter table message alter column board_id drop default;", "-- planted bug: default kept"),
    # ---- the walls of 3.0.0, still standing ----
    @("One post found on any board",                "$main\service\MessageService.java", "return messages.findByMessageIdAndBoardId(messageId, boardId);", "return messages.findById(messageId);"),
    @("Author need not be on the board",            "$main\service\MessageService.java", "if (request.postedBy() == null || !members.existsByBoardIdAndAccountId(boardId, request.postedBy())) {", "if (request.postedBy() == null) {"),
    @("Mentions looked for on board 1",             "$main\service\MentionService.java", "accounts.findMembersNamedIn(text, message.getBoardId())", "accounts.findMembersNamedIn(text, 1)"),
    @("Directory lists board 1",                    "$main\service\AccountService.java", "for (Account account : accounts.findMembersOf(boardId)) {", "for (Account account : accounts.findMembersOf(1)) {"),
    @("Account on no board shown a board",          "$main\security\CurrentBoard.java", "if (memberships.isEmpty()) {", "if (memberships.isEmpty() && false) {")
)

$utf8 = New-Object System.Text.UTF8Encoding $false

function Invoke-Tests {
    # Maven writes to stderr too; Windows PowerShell would turn that into an error under "Stop".
    $ErrorActionPreference = "Continue"
    & .\mvnw.cmd -q test "-Dtest=$tests" "-Dsurefire.failIfNoSpecifiedTests=false" *> $null
    return $LASTEXITCODE
}

Write-Host "Baseline: the tests must pass on the code as it is..."
if ((Invoke-Tests) -ne 0) {
    Write-Host "The tests fail without any planted bug. Run .\mvnw.cmd test and fix that first." -ForegroundColor Red
    exit 1
}
Write-Host "Baseline passes.`n"

$results = @()
$n = 0
foreach ($bug in $bugs) {
    $n++
    $name, $file, $find, $replace = $bug
    $original = [System.IO.File]::ReadAllText((Resolve-Path $file))
    $occurrences = ([regex]::Matches($original, [regex]::Escape($find))).Count
    if ($occurrences -ne 1) {
        Write-Host ("{0,2}. {1}: the line to change occurs {2} times in {3}; skipped." -f $n, $name, $occurrences, $file) -ForegroundColor Yellow
        $results += [pscustomobject]@{ Bug = $n; Name = $name; Result = "SKIPPED" }
        continue
    }
    try {
        [System.IO.File]::WriteAllText((Resolve-Path $file), $original.Replace($find, $replace), $utf8)
        Write-Host ("{0,2}. {1} ..." -f $n, $name) -NoNewline
        $code = Invoke-Tests
        $verdict = if ($code -ne 0) { "CAUGHT" } else { "MISSED" }
        Write-Host (" " + $verdict) -ForegroundColor $(if ($verdict -eq "CAUGHT") { "Green" } else { "Red" })
        $results += [pscustomobject]@{ Bug = $n; Name = $name; Result = $verdict }
    } finally {
        [System.IO.File]::WriteAllText((Resolve-Path $file), $original, $utf8)   # always put the file back
    }
}

$caught = ($results | Where-Object { $_.Result -eq "CAUGHT" }).Count
Write-Host ""
$results | Format-Table -AutoSize
Write-Host ("Caught {0} of {1} planted bugs." -f $caught, $bugs.Count)
