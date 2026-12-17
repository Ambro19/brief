import { useEffect, useState } from "react";
import { ApiError, NetworkError, api } from "../api";
import { useReportBusy } from "../lib/panelBusy";
import type { OperatorBoard, OperatorSummary, Session } from "../types";

/*
 * 3.2: the operator page. The operator runs the service (BRIEF_OWNER_USERNAME), not the boards on
 * it: this page shows how many accounts, boards and posts there are, and one line per board with
 * its owner and how busy it is. It never shows posts or who is on a board, and the server never
 * sends them. A board used for spam or abuse can be suspended here, and the suspension lifted.
 */

type Props = {
  session: Session;
  onSessionEnded: () => void;
};

const dateFormat = new Intl.DateTimeFormat(undefined, { year: "numeric", month: "short", day: "numeric" });

function dayOf(seconds: number): string {
  return dateFormat.format(new Date(seconds * 1000));
}

export function OperatorPanel({ session, onSessionEnded }: Props) {
  const [summary, setSummary] = useState<OperatorSummary | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  /** The board whose suspension is being changed, if any. */
  const [working, setWorking] = useState<number | null>(null);
  /** The board waiting for a second click to be suspended. */
  const [confirming, setConfirming] = useState<number | null>(null);
  useReportBusy(working !== null);

  function explain(failure: unknown) {
    if (failure instanceof ApiError && failure.status === 401) onSessionEnded();
    else if (failure instanceof ApiError && failure.status === 403) setProblem("Only the operator of this service can open this page.");
    else if (failure instanceof NetworkError) setProblem("The server isn't responding. Try again in a moment.");
    else setProblem("That didn't work. Try again in a moment.");
  }

  useEffect(() => {
    let current = true;
    api
      .operatorSummary(session.token)
      .then((answer) => current && setSummary(answer))
      .catch((failure) => current && explain(failure));
    return () => {
      current = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [session.token]);

  async function change(board: OperatorBoard, suspend: boolean) {
    setWorking(board.board_id);
    setProblem(null);
    try {
      const line = await api.setBoardSuspended(session.token, board.board_id, suspend);
      setSummary((before) =>
        before === null
          ? before
          : {
              ...before,
              suspended_boards: before.suspended_boards + (suspend && !board.suspended_at ? 1 : !suspend && board.suspended_at ? -1 : 0),
              boards_list: before.boards_list.map((one) => (one.board_id === line.board_id ? line : one)),
            },
      );
    } catch (failure) {
      if (failure instanceof ApiError && failure.status === 400) setProblem("You run that board yourself, so it can't be suspended.");
      else explain(failure);
    } finally {
      setWorking(null);
      setConfirming(null);
    }
  }

  return (
    <section className="operator" aria-label="Operator">
      <p className="operator-intro">
        The whole service at a glance. You see counts and who runs each board, never posts or members, unless you are on the board
        yourself.
      </p>

      {problem && (
        <p className="form-error" role="alert">
          {problem}
        </p>
      )}

      {summary === null ? (
        problem === null && <p className="quiet">Loading…</p>
      ) : (
        <>
          <dl className="operator-figures">
            <div>
              <dt>Accounts</dt>
              <dd>{summary.accounts}</dd>
            </div>
            <div>
              <dt>Boards</dt>
              <dd>{summary.boards}</dd>
            </div>
            <div>
              <dt>Posts this week</dt>
              <dd>{summary.posts_7_days}</dd>
            </div>
            <div>
              <dt>Posts in all</dt>
              <dd>{summary.posts}</dd>
            </div>
            <div>
              <dt>Suspended</dt>
              <dd>{summary.suspended_boards}</dd>
            </div>
          </dl>

          <div className="operator-table-wrap">
            <table className="operator-table">
              <caption>Boards, newest first</caption>
              <thead>
                <tr>
                  <th scope="col">Board</th>
                  <th scope="col">Run by</th>
                  <th scope="col" className="num">
                    Members
                  </th>
                  <th scope="col" className="num">
                    Posts (last 7 days)
                  </th>
                  <th scope="col">Started</th>
                  <th scope="col">
                    <span className="visually-hidden">Action</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {summary.boards_list.map((board) => (
                  <tr key={board.board_id} data-suspended={board.suspended_at !== null || undefined}>
                    <th scope="row">
                      {board.name}
                      {board.suspended_at !== null && <span className="operator-flag">Suspended {dayOf(board.suspended_at)}</span>}
                    </th>
                    <td>{board.owner ?? "nobody"}</td>
                    <td className="num">{board.members}</td>
                    <td className="num">
                      {board.posts} ({board.posts_7_days})
                    </td>
                    <td>{dayOf(board.created_at)}</td>
                    <td className="operator-action">
                      {board.owner === session.username || board.board_id === 1 ? null : board.suspended_at !== null ? (
                        <button
                          type="button"
                          className="btn btn-quiet"
                          disabled={working !== null}
                          aria-label={`Lift the suspension of ${board.name}`}
                          onClick={() => void change(board, false)}
                        >
                          {working === board.board_id ? "Lifting…" : "Lift suspension"}
                        </button>
                      ) : confirming === board.board_id ? (
                        <span className="operator-confirm">
                          <button
                            type="button"
                            className="btn btn-danger"
                            disabled={working !== null}
                            aria-label={`Suspend ${board.name}`}
                            // eslint-disable-next-line jsx-a11y/no-autofocus
                            autoFocus // the button that opened this one is gone: keep the keyboard here
                            onClick={() => void change(board, true)}
                          >
                            {working === board.board_id ? "Suspending…" : "Suspend"}
                          </button>
                          <button type="button" className="link" disabled={working !== null} onClick={() => setConfirming(null)}>
                            Cancel
                          </button>
                        </span>
                      ) : (
                        <button
                          type="button"
                          className="btn btn-quiet"
                          disabled={working !== null}
                          aria-label={`Suspend ${board.name}…`}
                          onClick={() => setConfirming(board.board_id)}
                        >
                          Suspend…
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="field-note">
            A suspended board keeps everything on it, but its members can't read or post there, and its invitation links stop working,
            until you lift the suspension.
          </p>
        </>
      )}
    </section>
  );
}
