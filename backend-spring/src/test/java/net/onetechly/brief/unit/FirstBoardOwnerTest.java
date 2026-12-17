package net.onetechly.brief.unit;

import net.onetechly.brief.entity.Account;
import net.onetechly.brief.entity.Board;
import net.onetechly.brief.repository.AccountRepository;
import net.onetechly.brief.repository.BoardMemberRepository;
import net.onetechly.brief.repository.BoardRepository;
import net.onetechly.brief.security.BoardOwner;
import net.onetechly.brief.service.FirstBoardOwner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/** 3.2.0: at start-up the member named by BRIEF_OWNER_USERNAME is stored as the owner of board 1, once. */
class FirstBoardOwnerTest {

    private AccountRepository accounts;
    private BoardRepository boards;
    private BoardMemberRepository members;
    private Board first;

    @BeforeEach
    void boardOneWithoutAnOwner() {
        accounts = mock(AccountRepository.class);
        boards = mock(BoardRepository.class);
        members = mock(BoardMemberRepository.class);
        first = new Board("Brief!", null, 1L);
        when(boards.findById(Board.FIRST)).thenReturn(Optional.of(first));
        Account ambro = new Account("AmbroLum", "hash");
        ambro.setAccountId(7);
        when(accounts.findByUsernameKey("ambrolum")).thenReturn(Optional.of(ambro));
    }

    private void run(String setting) {
        new FirstBoardOwner(new BoardOwner(setting), accounts, boards, members).run(null);
    }

    @Test
    void theSettingsMemberIsStored() {
        when(members.existsByBoardIdAndAccountId(Board.FIRST, 7)).thenReturn(true);
        when(boards.claimFirstBoard(7)).thenReturn(1);
        run("AmbroLum");
        verify(boards).claimFirstBoard(7); // one conditional update: "where owner_id is null"
    }

    @Test
    void anOwnerAlreadyStoredIsKept() {
        first.setOwnerId(9); // handed over earlier
        when(members.existsByBoardIdAndAccountId(Board.FIRST, 7)).thenReturn(true);
        run("AmbroLum");
        assertEquals(9, first.getOwnerId());
        verify(boards, never()).claimFirstBoard(anyInt());
    }

    @Test
    void nothingWithoutTheSettingOrForSomeoneNotOnBoardOne() {
        run("");
        run("Nobody");
        when(members.existsByBoardIdAndAccountId(Board.FIRST, 7)).thenReturn(false);
        run("AmbroLum");
        verify(boards, never()).claimFirstBoard(anyInt());
    }

    @Test
    void aDatabaseProblemDoesNotStopTheStart() {
        when(boards.findById(Board.FIRST)).thenThrow(new IllegalStateException("database down"));
        assertDoesNotThrow(() -> run("AmbroLum"));
    }
}
