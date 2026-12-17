# Brief! 3.2.0 - stage 2 of the three-stage test: deliberate bug injection.
#
# Plants one bug at a time in the 3.2.0 code, runs the tests that guard sign-up, the operator page
# and boards, and records whether they caught it (a test failed) or missed it (everything passed).
# The file is put back exactly as it was after each run, also if the script is stopped with Ctrl+C.
#
# Run from backend-spring, in the repo folder, on a clean working copy:
#     powershell -ExecutionPolicy Bypass -File tools\plant-bugs-3.2.0.ps1
#
# It takes about 45 to 70 minutes: one baseline run, then one run per planted bug (39 of them).
# The script changes nothing in Git; "git status" afterwards should show no change in src/.

$ErrorActionPreference = "Stop"
$tests = "SignupTest,StartABoardTest,OperatorTest,OwnBoardsTest,BoardIsolationTest,MigrationV10Test,ContractTest,MessageServiceTest,AccountServiceTest,InvitationServiceTest,FirstBoardOwnerTest,StartupReportTest,AccountEmailServiceTest,ClosedBoardTest"
$main = "src\main\java\net\onetechly\brief"

# Each bug: a name, the file, one exact line fragment to find (it must occur once), and what replaces it.
$bugs = @(
    @('Sign-up always open', "$main\security\Signup.java", 'return open;', 'return true;'),
    @('No board name, no invitation needed', "$main\service\AccountService.java", 'boolean startsWithoutInvitation = starting && (signup.isOpen() || !board.isClosed());', 'boolean startsWithoutInvitation = signup.isOpen() || !board.isClosed();'),
    @('Invitation and new board together', "$main\service\AccountService.java", 'if (invitationGiven && starting) {', 'if (false) {'),
    @('Board name checked after the account is stored', "$main\service\AccountService.java", 'String boardName = starting ? BoardService.cleanName(registration.board()) : null;', 'String boardName = starting ? registration.board() : null;'),
    @('Starter also put on board 1', "$main\service\AccountService.java", '            boardService.create(saved.getAccountId(), boardName);', '            boardService.create(saved.getAccountId(), boardName); members.save(new BoardMember(Board.FIRST, saved.getAccountId(), invitations.now()));'),
    @('No limit on starting boards', "$main\controller\AccountController.java", 'loginRateLimiter.acquire(LoginRateLimiter.keyForAction("start", clientAddress.of(request))); // 429 when over', '// (planted bug: no limit)'),
    @('Unconfirmed address makes invitation links', "$main\controller\InvitationController.java", 'emailService.requireMayPost(caller); // 3.2.0: same rule as above', '// (planted bug: no check)'),
    @('Health does not say sign-up', "$main\controller\HealthController.java", 'body.put("signup", signup.name()); // 3.2.0', '// (planted bug)'),
    @('Suspended board still answers', "$main\security\CurrentBoard.java", 'return notSuspended(resolve());', 'return resolve();'),
    @('Invitations to a suspended board work', "$main\service\InvitationService.java", '.filter(found -> boards.findById(found.getBoardId()).map(board -> !board.isSuspended()).orElse(false))', '.filter(found -> true)'),
    @('Anyone opens the operator page', "$main\service\OperatorService.java", 'return accounts.findById(callerId).filter(operator::isOwner).orElseThrow(ForbiddenException::new);', 'return accounts.findById(callerId).orElseThrow(ForbiddenException::new);'),
    @('Operator suspends their own board', "$main\service\OperatorService.java", 'if (ownership.isOwner(boardId, caller) || boardId == Board.FIRST) {', 'if (boardId == Board.FIRST) {'),
    @('Board 1 can be suspended', "$main\service\OperatorService.java", 'if (ownership.isOwner(boardId, caller) || boardId == Board.FIRST) {', 'if (ownership.isOwner(boardId, caller)) {'),
    @('A suspended board can be left', "$main\service\BoardService.java", 'if (boards.findById(boardId).map(Board::isSuspended).orElse(false)) {', 'if (false) {'),
    @('No hourly cap on new boards', "$main\service\BoardService.java", 'if (boards.countByCreatedAtGreaterThanEqual(hourAgo) >= SIGNUP_BOARDS_PER_HOUR) {', 'if (false) {'),
    @('Lifting does nothing', "$main\service\OperatorService.java", '            board.setSuspendedAt(null);', '            // (planted bug: still suspended)'),
    @('Boards list never says suspended', "$main\service\BoardService.java", '(int) members.countByBoardId(board.getBoardId()), board.isSuspended());', '(int) members.countByBoardId(board.getBoardId()), false);'),
    @('is_operator never set', "$main\service\AccountEmailService.java", 'owner.isOwner(account)); // 3.2.0: BRIEF_OWNER_USERNAME names the operator', 'false); // (planted bug)'),
    @('V10: no suspension column', 'src\main\resources\db\migration\V10__board_suspension.sql', 'alter table board add column suspended_at bigint;', '-- planted bug: no column'),
    @('Board 1 never handed over', "$main\service\BoardService.java", 'boolean runsIt = ownership.isOwner(boardId, account);', 'boolean runsIt = boardId != Board.FIRST && ownership.isOwner(boardId, account);'),
    @('Empty board 1 deleted', "$main\service\BoardService.java", '} else if (board.getBoardId() == Board.FIRST) {', '} else if (false) {'),
    @('Stored owner of board 1 ignored', "$main\security\BoardOwnership.java", '.map(board -> board.getOwnerId() != null', '.map(board -> board.getOwnerId() != null && boardId != Board.FIRST'),
    @('Start-up stores no owner', "$main\service\FirstBoardOwner.java", 'if (boards.claimFirstBoard(account.getAccountId()) == 0) {', 'if (true) {'),
    @('Start-up overwrites a handed-over owner', "$main\service\FirstBoardOwner.java", 'if (first == null || first.getOwnerId() != null) {', 'if (first == null) {'),
    @('Database host in the log', "$main\config\StartupReport.java", 'return "Database: PostgreSQL (address and credentials hidden).";', 'return "Database: PostgreSQL, " + shown + ".";'),
    @('Board header ignored', "$main\security\CurrentBoard.java", 'Integer chosen = chosenBoard();', 'Integer chosen = null;'),
    @('Header may name any board', "$main\security\CurrentBoard.java", 'if (!members.existsByBoardIdAndAccountId(chosen, callerId)) {', 'if (false) {'),
    @('Creator not put on the new board', "$main\service\BoardService.java", 'members.save(new BoardMember(saved.getBoardId(), accountId, now));', '// (planted bug: no membership)'),
    @('No limit on boards per member', "$main\service\BoardService.java", 'if (boards.countByOwnerId(accountId) >= MAX_OWNED) {', 'if (false) {'),
    @('Direction-reversing characters in a name', "$main\service\BoardService.java", 'return Character.isISOControl(codePoint) || isBidiControl(codePoint);', 'return Character.isISOControl(codePoint);'),
    @('Unconfirmed member creates a board', "$main\controller\BoardController.java", 'emailService.requireMayPost(caller);', '// (planted bug: no check)'),
    @('The last board can be left', "$main\service\BoardService.java", 'if (members.findByAccountIdOrderByBoardIdAsc(accountId).size() <= 1) {', 'if (false) {'),
    @('Board not handed over', "$main\service\BoardService.java", 'board.setOwnerId(next.get().getAccountId());', '// (planted bug: not handed over)'),
    @('Deleting an account hands nothing over', "$main\service\AccountDeletionService.java", 'boardService.ownerLeaves(board, accountId);', '// (planted bug: nothing handed over)'),
    @('Mailed invitation accepted from any inbox', "$main\service\InvitationService.java", 'if (invitation.getEmail() != null && !isConfirmedAddressOf(caller, invitation.getEmail())) {', 'if (false) {'),
    @('Invitation usable whoever sent it', "$main\service\InvitationService.java", '.filter(inviter -> ownership.isOwner(found.getBoardId(), inviter)).isPresent());', '.filter(inviter -> true).isPresent());'),
    @('is_owner about board 1 only', "$main\controller\AccountEmailController.java", 'return profile.withOwner(owner);', 'return profile;'),
    @('One post found on any board', "$main\service\MessageService.java", 'return messages.findByMessageIdAndBoardId(messageId, boardId);', 'return messages.findById(messageId);'),
    @('Directory lists board 1', "$main\service\AccountService.java", 'for (Account account : accounts.findMembersOf(boardId)) {', 'for (Account account : accounts.findMembersOf(1)) {')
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
