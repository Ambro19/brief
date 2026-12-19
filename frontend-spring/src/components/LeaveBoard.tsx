import { useState } from "react";
import { ApiError, NetworkError, api } from "../api";
import type { BoardSummary, Session } from "../types";

/*
 * 3.1: "Leave this board", under the board list in the rail (only for members on more than one
 * board: an account must keep one). Asks once more before acting, in the page, not in a browser
 * dialog. Leaving deletes the member's posts on that board. A board they run goes to the member
 * who joined it first, or is deleted when nobody else is on it (3.2: board 1 too can be left; it
 * is never deleted). 3.2.1: on a phone it sits in the menu.
 */

type Props = {
  session: Session;
  board: BoardSummary;
  /** Left: the boards the member is still on, to open the first of them. */
  onLeft: (remaining: BoardSummary[]) => void;
  onSessionEnded: () => void;
};

export function LeaveBoard({ session, board, onLeft, onSessionEnded }: Props) {
  const [asking, setAsking] = useState(false);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);

  async function leave() {
    setBusy(true);
    setProblem(null);
    try {
      onLeft(await api.leaveBoard(session.token, board.board_id));
    } catch (failure) {
      if (failure instanceof ApiError && failure.status === 401) onSessionEnded();
      else if (failure instanceof NetworkError) setProblem("The server isn't responding. Try again in a moment.");
      else setProblem("This board can't be left now.");
      setBusy(false);
    }
  }

  if (!asking) {
    return (
      <button type="button" className="link leave-board" onClick={() => setAsking(true)}>
        Leave this board
      </button>
    );
  }
  const others = board.members - 1;
  return (
    <div className="leave-ask" role="group" aria-label={`Leave ${board.name}`}>
      <p className="field-note">
        Leave {board.name}? Your posts on it are deleted.
        {board.is_owner
          ? others > 0
            ? " You run it: it goes to the member who joined it first."
            : board.board_id === 1
              ? " Nobody else is on it; it stays, empty."
              : " Nobody else is on it, so it is deleted."
          : ""}
      </p>
      {problem && (
        <p className="form-error" role="alert">
          {problem}
        </p>
      )}
      <p className="banner-actions">
        <button type="button" className="btn btn-quiet" disabled={busy} onClick={() => void leave()}>
          {busy ? "Leaving…" : "Leave"}
        </button>
        <button type="button" className="btn btn-quiet" disabled={busy} onClick={() => setAsking(false)}>
          Cancel
        </button>
      </p>
    </div>
  );
}
