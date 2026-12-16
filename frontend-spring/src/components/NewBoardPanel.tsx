import { useState } from "react";
import { ApiError, NetworkError, api } from "../api";
import { useReportBusy } from "../lib/panelBusy";
import type { BoardSummary, Session } from "../types";

/*
 * 3.1: "New board". A member names a board; they run it and are its only member until they invite
 * people (the app opens "Invite people" on the new board right after). Up to 10 boards each; there
 * are no plans or prices yet.
 */

/** The longest name, as the server allows (BoardService.NAME_MAX). */
const NAME_MAX = 60;
/** How many boards one member may run (BoardService.MAX_OWNED). */
const MAX_OWNED = 10;

type Props = {
  session: Session;
  /** The boards the member is on, to tell them about the limit before they try; null if not known. */
  boards: BoardSummary[] | null;
  onCreated: (board: BoardSummary) => void;
  onSessionEnded: () => void;
};

export function NewBoardPanel({ session, boards, onCreated, onSessionEnded }: Props) {
  const [name, setName] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  useReportBusy(busy);
  const owned = boards?.filter((board) => board.is_owner).length ?? 0;
  const atLimit = owned >= MAX_OWNED;
  const trimmed = name.trim();

  async function create(event: React.FormEvent) {
    event.preventDefault();
    if (trimmed === "" || busy) return;
    setBusy(true);
    setProblem(null);
    try {
      onCreated(await api.createBoard(session.token, trimmed));
    } catch (failure) {
      if (failure instanceof ApiError && failure.status === 401) {
        onSessionEnded();
      } else if (failure instanceof ApiError && failure.status === 403) {
        setProblem("Confirm your email address first: the link is in your inbox.");
      } else if (failure instanceof ApiError && failure.status === 400) {
        setProblem(
          atLimit
            ? `You run ${MAX_OWNED} boards, the most for now.`
            : `A name needs 1 to ${NAME_MAX} characters. If it has those, you may already run ${MAX_OWNED} boards, the most for now.`,
        );
      } else if (failure instanceof NetworkError) {
        setProblem("The server isn't responding. Try again in a moment.");
      } else {
        setProblem("The board couldn't be created. Try again.");
      }
      setBusy(false);
    }
  }

  return (
    <section className="card" aria-label="New board">
      <h2 className="card-title">A board of your own</h2>
      <p>
        A board is a separate place, with its own members and its own posts. You run the boards you create: you invite people onto
        them, and nobody else can see them. Your other boards stay as they are.
      </p>
      {atLimit ? (
        <p className="field-note">You run {MAX_OWNED} boards, the most for now.</p>
      ) : (
        <form className="auth-form" onSubmit={(event) => void create(event)}>
          <label htmlFor="board-name">Name</label>
          <input
            id="board-name"
            value={name}
            maxLength={NAME_MAX}
            autoComplete="off"
            placeholder="Book club, Family, Our team…"
            onChange={(event) => setName(event.target.value)}
          />
          {problem && (
            <p className="form-error" role="alert">
              {problem}
            </p>
          )}
          <button type="submit" className="btn btn-primary" disabled={busy || trimmed === ""}>
            {busy ? "Creating…" : "Create board"}
          </button>
          <p className="field-note">Next, you invite people to it. Members can change between their boards at the top left.</p>
        </form>
      )}
    </section>
  );
}
