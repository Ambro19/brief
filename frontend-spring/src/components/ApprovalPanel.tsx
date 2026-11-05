import { useEffect, useRef, useState } from "react";
import { ApiError, NetworkError, api } from "../api";

/*
 * 2.9: the page an approval link opens (/?approve=<secret>), mailed to the CURRENT address when a
 * member asks to change it. It shows what would change and asks; only a button press acts.
 * Opening the link does nothing by itself, so a curious click, or a mail scanner that runs the
 * page, cannot approve a change (independent review of 2.9.0). Works signed in or not: the link
 * is the proof.
 */

type State =
  | { kind: "loading" }
  | { kind: "ask"; username: string; email: string; newEmail: string }
  | { kind: "approved"; newEmail: string }
  | { kind: "denied" }
  | { kind: "gone" }
  | { kind: "unreachable" };

export function ApprovalPanel({ secret, onClose }: { secret: string; onClose: () => void }) {
  const [state, setState] = useState<State>({ kind: "loading" });
  const [busy, setBusy] = useState(false);
  const panel = useRef<HTMLElement>(null);

  useEffect(() => {
    let current = true;
    api.changeApproval(secret).then(
      (found) => current && setState({ kind: "ask", username: found.username, email: found.email, newEmail: found.new_email }),
      (problem) => current && setState(problem instanceof NetworkError ? { kind: "unreachable" } : { kind: "gone" }),
    );
    return () => {
      current = false;
    };
  }, [secret]);

  // On a phone the board's column comes after the sign-in form: bring the question into view.
  useEffect(() => {
    if (state.kind !== "loading") panel.current?.scrollIntoView({ block: "start", behavior: "smooth" });
  }, [state.kind]);

  async function answer(approve: boolean) {
    if (state.kind !== "ask") return;
    setBusy(true);
    try {
      if (approve) {
        await api.approveChange(secret);
        setState({ kind: "approved", newEmail: state.newEmail });
      } else {
        await api.denyChange(secret);
        setState({ kind: "denied" });
      }
    } catch (problem) {
      setState(problem instanceof NetworkError ? { kind: "unreachable" } : problem instanceof ApiError ? { kind: "gone" } : { kind: "gone" });
    } finally {
      setBusy(false);
    }
  }

  if (state.kind === "loading") return null;
  return (
    <section ref={panel} className="card approval" aria-label="Change of email address">
      <h2 className="card-title">Change of email address</h2>
      {state.kind === "ask" ? (
        <>
          <p>
            Someone signed in as <strong>{state.username}</strong> asked to change the account's email address from{" "}
            <strong>{state.email}</strong> to <strong>{state.newEmail}</strong>.
          </p>
          <p className="banner-actions">
            <button type="button" className="btn btn-primary" disabled={busy} onClick={() => void answer(true)}>
              Approve
            </button>
            <button type="button" className="btn btn-quiet" disabled={busy} onClick={() => void answer(false)}>
              This wasn't me
            </button>
          </p>
          <p className="field-note">If you approve, we send a link to {state.newEmail}: open it there to finish.</p>
        </>
      ) : state.kind === "approved" ? (
        <p>
          Approved. We sent a link to <strong>{state.newEmail}</strong>: open it there to finish. Until then the account keeps its
          current address.
        </p>
      ) : state.kind === "denied" ? (
        <p>
          The change is cancelled and nothing was changed. Someone may know your password: change it now in <em>Your account</em>, or
          use <em>Forgot password?</em> with your address. Either signs every other device out.
        </p>
      ) : state.kind === "unreachable" ? (
        <p>The server isn't responding. Open the link again in a moment.</p>
      ) : (
        <p>
          This link no longer works: it was used, it expired after 24 hours, or the change was cancelled or replaced. To change the
          address, start again in <em>Your account</em>.
        </p>
      )}
      {state.kind !== "ask" && (
        <p>
          <button type="button" className="link" onClick={onClose}>
            Close
          </button>
        </p>
      )}
    </section>
  );
}
