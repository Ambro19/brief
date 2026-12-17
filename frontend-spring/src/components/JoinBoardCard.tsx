import { useState } from "react";
import { ApiError, NetworkError, api } from "../api";
import type { BoardSummary, Session } from "../types";
import type { OpenInvitation } from "./AuthPanel";

/*
 * 3.1: an invitation link opened by someone who is already signed in. Until 3.1 such a link was
 * only for creating a new account; now a member joins the invitation's board with one button.
 * Opening the link does nothing by itself: only the button acts, as with the approval page (2.9).
 *
 * The server decides: a link mailed to an address joins only the account whose confirmed
 * address it is (403 otherwise); a link made to pass on joins whoever holds it.
 */

type Props = {
  session: Session;
  invitation: OpenInvitation;
  /** The board the member is now on: the app switches to it. */
  onJoined: (board: BoardSummary) => void;
  onDismiss: () => void;
  onSessionEnded: () => void;
};

export function JoinBoardCard({ session, invitation, onJoined, onDismiss, onSessionEnded }: Props) {
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const { info, secret } = invitation;
  const boardName = info.board ?? "Brief!";

  async function join() {
    setBusy(true);
    setProblem(null);
    try {
      onJoined(await api.acceptInvitation(session.token, secret));
    } catch (failure) {
      if (failure instanceof ApiError && failure.status === 401) {
        onSessionEnded();
      } else if (failure instanceof ApiError && failure.status === 403) {
        setProblem(
          info.email
            ? `This invitation was sent to ${info.email}, which is not the confirmed address of the account signed in here (${session.username}). Sign in with the account that uses that address to join.`
            : "This invitation can't be used by this account.",
        );
      } else if (failure instanceof NetworkError) {
        setProblem("The server isn't responding. Try again in a moment.");
      } else {
        setProblem("This invitation no longer works: it was used, withdrawn, or it expired. Ask the person who invited you for a new one.");
      }
    } finally {
      setBusy(false);
    }
  }

  // 3.2: the member's own link (the owner checking what it looks like, as on December 16). Joining
  // a board one already runs makes no sense, so the card says what the link does instead.
  if (info.inviter.toLowerCase() === session.username.toLowerCase()) {
    return (
      <section className="card join" aria-label="Invitation">
        <h2 className="card-title">This is your own invitation to {boardName}</h2>
        <p>
          It works for whoever you send it to: they'll see "{info.inviter} invited you to {boardName}" and can create an account or sign
          in to join. You're already on {boardName}.
        </p>
        <p className="banner-actions">
          <button type="button" className="btn btn-quiet" onClick={onDismiss}>
            Close
          </button>
        </p>
      </section>
    );
  }

  return (
    <section className="card join" aria-label="Invitation">
      <h2 className="card-title">
        {info.inviter} invited you to {boardName}
      </h2>
      <p>
        You're signed in as <strong>{session.username}</strong>. Join with this account, and {boardName} appears in your list of
        boards next to the ones you're already on.
      </p>
      {problem && (
        <p className="form-error" role="alert">
          {problem}
        </p>
      )}
      <p className="banner-actions">
        <button type="button" className="btn btn-primary" disabled={busy} onClick={() => void join()}>
          {busy ? "Joining…" : `Join ${boardName}`}
        </button>
        <button type="button" className="btn btn-quiet" disabled={busy} onClick={onDismiss}>
          Not now
        </button>
      </p>
    </section>
  );
}
