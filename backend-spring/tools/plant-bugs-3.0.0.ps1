# Brief! 3.0.0 - stage 2 of the three-stage test: deliberate bug injection.
#
# Plants one bug at a time in the 3.0.0 code, runs the tests that guard boards, and records
# whether they caught it (a test failed) or missed it (everything passed). The file is put back
# exactly as it was after each run, also if the script is stopped with Ctrl+C.
#
# Run from backend-spring, on a clean working copy:
#     powershell -ExecutionPolicy Bypass -File tools\plant-bugs-3.0.0.ps1
#
# It takes about 25 to 35 minutes: one baseline run, then one run per planted bug (24 of them).
# The script changes nothing in Git; "git status" afterwards should show no change in src/.

$ErrorActionPreference = "Stop"
$tests = "BoardIsolationTest,MigrationV8Test,ContractTest,MessageServiceTest,MentionServiceTest,AccountServiceTest,InvitationServiceTest"
$main = "src\main\java\net\onetechly\brief"

# Each bug: a name, the file, one exact line fragment to find (it must occur once), and what replaces it.
$bugs = @(
    @("Board list reads board 1 always",            "$main\service\MessageService.java",  "return messages.findByBoardIdOrderByMessageIdAsc(boardId);", "return messages.findByBoardIdOrderByMessageIdAsc(1);"),
    @("One post found on any board",                "$main\service\MessageService.java",  "return messages.findByMessageIdAndBoardId(messageId, boardId);", "return messages.findById(messageId);"),
    @("Author need not be on the board",            "$main\service\MessageService.java",  "if (request.postedBy() == null || !members.existsByBoardIdAndAccountId(boardId, request.postedBy())) {", "if (request.postedBy() == null) {"),
    @("New post saved on board 1",                  "$main\service\MessageService.java",  "new Message(boardId, request.postedBy()", "new Message(1, request.postedBy()"),
    @("Paged list reads board 1",                   "$main\service\MessageService.java",  "? messages.findByBoardIdOrderByMessageIdDesc(boardId, oneExtra)", "? messages.findByBoardIdOrderByMessageIdDesc(1, oneExtra)"),
    @("Member's posts read from board 1",           "$main\service\MessageService.java",  "return messages.findByBoardIdAndPostedByOrderByMessageIdAsc(boardId, accountId);", "return messages.findByBoardIdAndPostedByOrderByMessageIdAsc(1, accountId);"),
    @("Edit finds a post on any board",             "$main\service\MessageService.java",  "Message message = messages.findByMessageIdAndBoardId(messageId, boardId).orElseThrow(BadRequestException::new);", "Message message = messages.findById(messageId).orElseThrow(BadRequestException::new);"),
    @("Delete finds a post on any board",           "$main\service\MessageService.java",  "Optional<Message> existing = messages.findByMessageIdAndBoardId(messageId, boardId);", "Optional<Message> existing = messages.findById(messageId);"),
    @("Mentions looked for on board 1",             "$main\service\MentionService.java",  "accounts.findMembersNamedIn(text, message.getBoardId())", "accounts.findMembersNamedIn(text, 1)"),
    @("Mentions of a non-member answered",          "$main\service\MentionService.java",  "if (!members.existsByBoardIdAndAccountId(boardId, accountId)) {", "if (accountId < 0) {"),
    @("Mentions read from board 1",                 "$main\service\MentionService.java",  "return mentions.findMessagesMentioning(accountId, boardId);", "return mentions.findMessagesMentioning(accountId, 1);"),
    @("Directory lists board 1",                    "$main\service\AccountService.java",  "for (Account account : accounts.findMembersOf(boardId)) {", "for (Account account : accounts.findMembersOf(1)) {"),
    @("Directory finds anyone on any board",        "$main\service\AccountService.java",  "Account account = accounts.findMemberOf(accountId, boardId).orElseThrow(NotFoundException::new);", "Account account = accounts.findById(accountId).orElseThrow(NotFoundException::new);"),
    @("Invited newcomer joins board 1",             "$main\service\AccountService.java",  "int boardId = invitation == null ? Board.FIRST : invitation.getBoardId();", "int boardId = Board.FIRST;"),
    @("Newcomer joins no board",                    "$main\service\AccountService.java",  "members.save(new BoardMember(boardId, saved.getAccountId(), invitations.now()));", "// (planted bug: no membership)"),
    @("Account on no board shown board 1",          "$main\security\CurrentBoard.java",   "throw new ForbiddenException();", "return Board.FIRST;"),
    @("Signed-in caller always on board 1",         "$main\security\CurrentBoard.java",   "return boardOf(callerId);", "return Board.FIRST;"),
    @("Withdraw ignores the board",                 "$main\service\InvitationService.java", ".filter(found -> found.getBoardId().equals(boardId))", ".filter(found -> true)"),
    @("Owner setting runs every board",             "$main\service\InvitationService.java", "if (!owner.isOwner(caller) || boardId != Board.FIRST) {", "if (!owner.isOwner(caller)) {"),
    @("Invitation usable for any board",            "$main\service\InvitationService.java", ".filter(found -> found.getBoardId() == Board.FIRST);", ".filter(found -> true);"),
    @("Repair at start does nothing",               "$main\service\BoardMembershipRepair.java", "int moved = members.addAccountsOnNoBoardToBoardOne(System.currentTimeMillis() / 1000);", "int moved = 0;"),
    @("V8: no default for rows of 2.9.2",           "src\main\resources\db\migration\V8__boards.sql", "alter table message add column board_id integer default 1 not null;", "alter table message add column board_id integer default 1 not null; alter table message alter column board_id drop default;"),
    @("V8: existing accounts on no board",          "src\main\resources\db\migration\V8__boards.sql", "select 1, account_id, 1796860800 from account;", "select 1, account_id, 1796860800 from account where 1 = 0;"),
    @("V8: board counter not moved past 1",         "src\main\resources\db\migration\V8__boards.sql", "alter table board alter column board_id restart with 2;", "-- planted bug: no restart")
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
