import { useState } from "react";
import { ApiError, NetworkError, api } from "../api";
import type { Profile, ServerInfo, Session } from "../types";
import { passwordProblem } from "./AuthPanel";
import { useReportBusy } from "../lib/panelBusy";

/*
 * 2.9 "Ready for a team": the two changes a member makes while signed in, as two cards in
 * Your account. Shown only when the server says it can do them (ServerInfo.accountChanges).
 *
 *   Password        the current password, the new one twice. Every other device is signed out,
 *                   and this one gets a new token (as after "Sign out everywhere else").
 *   Email address   for a confirmed address only (an unconfirmed one is corrected in the
 *                   "Check your email" step on the board). The current address approves the
 *                   change first; then the new address gets its link. The account keeps the old
 *                   address until that link is opened. A password alone cannot move an account.
 */

/** "in a minute" / "in 3 minutes", from a Retry-After the server sent (or a few minutes without one). */
function waitText(seconds: number | null): string {
  if (seconds === null) return "a few minutes";
  const minutes = Math.ceil(seconds / 60);
  return minutes <= 1 ? "a minute" : `${minutes} minutes`;
}

type Note = { text: string; tone: "good" | "bad" | "info" };

interface PasswordProps {
  session: Session;
  server: ServerInfo;
  /** The server gave this device a new token for the same session. */
  onTokenRenewed: (token: string) => void;
  onSessionEnded: () => void;
}

export function PasswordCard({ session, server, onTokenRenewed, onSessionEnded }: PasswordProps) {
  const [current, setCurrent] = useState("");
  const [next, setNext] = useState("");
  const [again, setAgain] = useState("");
  const [busy, setBusy] = useState(false);
  useReportBusy(busy); // 2.9.2: Refresh leaves the panel alone while this is busy
  const [note, setNote] = useState<Note | null>(null);

  function edited() {
    setNote(null);
  }

  async function change() {
    if (current === "") return setNote({ text: "Enter your current password.", tone: "bad" });
    // The same rule the server applies, said before anything is sent (as when creating an account).
    const weakness = passwordProblem(next, session.username, server.passwordPolicy);
    if (weakness) return setNote({ text: weakness, tone: "bad" });
    if (again !== next) return setNote({ text: "The two new passwords are not the same. Type them again.", tone: "bad" });
    setBusy(true);
    setNote(null);
    try {
      const token = await api.changePassword(session.token, current, next);
      onTokenRenewed(token);
      setCurrent("");
      setNext("");
      setAgain("");
      setNote({ text: "Password changed. Every other device was signed out; this one stays signed in.", tone: "good" });
    } catch (problem) {
      if (problem instanceof NetworkError) setNote({ text: "The server isn't responding. Your password didn't change.", tone: "bad" });
      else if (problem instanceof ApiError && problem.status === 401) onSessionEnded();
      else if (problem instanceof ApiError && problem.status === 403)
        setNote({ text: "That isn't your current password. Nothing changed.", tone: "bad" });
      else if (problem instanceof ApiError && problem.status === 400)
        setNote({ text: "The server didn't accept the new password. Choose another.", tone: "bad" });
      else if (problem instanceof ApiError && problem.status === 409)
        // A sign-in from before 2.8 names no session to keep signed in: one fresh sign-in fixes that.
        setNote({ text: "Sign out and sign in again first, then change your password.", tone: "bad" });
      else if (problem instanceof ApiError && problem.status === 429)
        setNote({ text: `Too many wrong passwords. Wait ${waitText(problem.retryAfterSeconds)}, then try again.`, tone: "bad" });
      else setNote({ text: "That didn't work. Your password didn't change.", tone: "bad" });
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="card">
      <h2 className="card-title">Password</h2>
      <form
        className="auth-form"
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
          void change();
        }}
      >
        {/* A hidden username lets password managers file the new password under the right account. */}
        <input type="text" name="username" autoComplete="username" value={session.username} readOnly hidden style={{ display: "none" }} />
        <label htmlFor="change-current">Current password</label>
        <input
          id="change-current"
          type="password"
          autoComplete="current-password"
          value={current}
          onChange={(event) => {
            setCurrent(event.target.value);
            edited();
          }}
        />
        <label htmlFor="change-new">New password</label>
        <input
          id="change-new"
          type="password"
          autoComplete="new-password"
          value={next}
          onChange={(event) => {
            setNext(event.target.value);
            edited();
          }}
        />
        <label htmlFor="change-again">New password, again</label>
        <input
          id="change-again"
          type="password"
          autoComplete="new-password"
          value={again}
          onChange={(event) => {
            setAgain(event.target.value);
            edited();
          }}
        />
        <p className="field-note">Changing it signs out every other device where you're signed in.</p>
        {note && (
          <p className="field-note" data-tone={note.tone} role={note.tone === "bad" ? "alert" : "status"}>
            {note.text}
          </p>
        )}
        <button type="submit" className="btn btn-primary" disabled={busy}>
          {busy ? "Changing…" : "Change password"}
        </button>
      </form>
    </div>
  );
}

interface EmailProps {
  session: Session;
  profile: Profile;
  /** The server answered with the account as it is now. */
  onProfile: (profile: Profile) => void;
  /** Reads the account again (the link may have been opened on another device). */
  onReload: () => Promise<Profile | null>;
  onSessionEnded: () => void;
}

export function EmailAddressCard({ session, profile, onProfile, onReload, onSessionEnded }: EmailProps) {
  const [address, setAddress] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  useReportBusy(busy); // 2.9.2: Refresh leaves the panel alone while this is busy
  const [note, setNote] = useState<Note | null>(null);
  const pending = profile.pending_email ?? null;

  function failed(problem: unknown, nothingChanged: string) {
    if (problem instanceof NetworkError) setNote({ text: `The server isn't responding. ${nothingChanged}`, tone: "bad" });
    else if (problem instanceof ApiError && problem.status === 401) onSessionEnded();
    else if (problem instanceof ApiError && problem.status === 403)
      setNote({ text: `That password isn't right. ${nothingChanged}`, tone: "bad" });
    else if (problem instanceof ApiError && problem.status === 400)
      setNote({
        text: "That address can't be used. Check it: it may be your current address, or another account may have it.",
        tone: "bad",
      });
    else if (problem instanceof ApiError && problem.status === 422)
      setNote({
        text: "Mail to that address, or to your current one, bounced in the last day. Check the spelling, or try again tomorrow.",
        tone: "bad",
      });
    else if (problem instanceof ApiError && problem.status === 429)
      setNote({ text: `Wait ${waitText(problem.retryAfterSeconds)}, then try again.`, tone: "bad" });
    else setNote({ text: `That didn't work. ${nothingChanged}`, tone: "bad" });
  }

  async function requestChange() {
    if (address.trim() === "") return setNote({ text: "Enter the new address.", tone: "bad" });
    if (password === "") return setNote({ text: "Enter your password.", tone: "bad" });
    setBusy(true);
    setNote(null);
    try {
      onProfile(await api.requestEmailChange(session.token, address.trim(), password));
      setAddress("");
      setPassword("");
      setNote({ text: `Approval link sent to ${profile.email}.`, tone: "good" });
    } catch (problem) {
      failed(problem, "Your address didn't change.");
    } finally {
      setBusy(false);
    }
  }

  async function cancel() {
    setBusy(true);
    setNote(null);
    try {
      onProfile(await api.cancelEmailChange(session.token));
      setNote({ text: `The change was cancelled. Your address stays ${profile.email}.`, tone: "info" });
    } catch (problem) {
      failed(problem, "Nothing changed.");
    } finally {
      setBusy(false);
    }
  }

  async function checkAgain() {
    setBusy(true);
    setNote(null);
    const now = await onReload();
    setBusy(false);
    if (now === null) setNote({ text: "That couldn't be checked. Try again in a moment.", tone: "bad" });
    else if (now.pending_email) setNote({ text: "Not done yet. Open the link in the mail, then check again.", tone: "info" });
    else if (now.email !== profile.email) setNote({ text: `Done: your address is now ${now.email}.`, tone: "good" });
    else setNote({ text: "No change is waiting any more: it was cancelled, or its link expired.", tone: "info" });
  }

  return (
    <div className="card">
      <h2 className="card-title">Email address</h2>
      <p>
        Your address is <strong>{profile.email}</strong>, confirmed. Password links and notices go there.
      </p>
      {pending ? (
        <>
          {profile.pending_email_bounced ? (
            <p className="field-note" data-tone="bad" role="alert">
              Mail to <strong>{pending}</strong> couldn't be delivered. Cancel the change, check the spelling, and try again.
            </p>
          ) : profile.pending_email_step === "confirm" ? (
            <p>
              Approved. We sent a link to <strong>{pending}</strong>: open it there to finish. Until then, your account keeps{" "}
              {profile.email}. The link works for 24 hours.
            </p>
          ) : (
            <p>
              Changing to <strong>{pending}</strong>. First, approve it: we sent a link to <strong>{profile.email}</strong>. Then a link
              goes to the new address. The link works for 24 hours.
            </p>
          )}
          <p className="banner-actions">
            <button type="button" className="btn btn-quiet" disabled={busy} onClick={() => void checkAgain()}>
              I've opened it
            </button>
            <button type="button" className="link" disabled={busy} onClick={() => void cancel()}>
              Cancel the change
            </button>
          </p>
        </>
      ) : (
        <form
          className="auth-form"
          noValidate
          onSubmit={(event) => {
            event.preventDefault();
            void requestChange();
          }}
        >
          {/*
            2.9.2: a password manager that fills "Your password" also fills a username into the visible
            field just before it, which was "New email address" (first pilot: it showed "Gilberto"). So
            the password comes first, after a hidden username field (Chrome's recommended pattern), and
            the new address after it, where no password manager looks for a username.
          */}
          <input type="text" name="username" autoComplete="username" value={session.username} readOnly hidden style={{ display: "none" }} />
          <label htmlFor="change-email-password">Your password</label>
          <input
            id="change-email-password"
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={(event) => {
              setPassword(event.target.value);
              setNote(null);
            }}
          />
          <label htmlFor="change-email">New email address</label>
          <input
            id="change-email"
            type="email"
            autoComplete="email"
            maxLength={254}
            value={address}
            onChange={(event) => {
              setAddress(event.target.value);
              setNote(null);
            }}
          />
          <p className="field-note">
            We send a link to your current address to approve the change, then one to the new address. Can't read your current address
            any more? Write to support@briefmessage.net.
          </p>
          <button type="submit" className="btn btn-primary" disabled={busy}>
            {busy ? "Sending…" : "Send confirmation link"}
          </button>
        </form>
      )}
      {note && (
        <p className="field-note" data-tone={note.tone} role={note.tone === "bad" ? "alert" : "status"}>
          {note.text}
        </p>
      )}
    </div>
  );
}
