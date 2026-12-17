import { useId, useState } from "react";
import { MAX_MESSAGE_LENGTH } from "../types";
import type { ServerInfo } from "../types";
import { Ruler } from "./Ruler";

/*
 * 3.2: the front page. A visitor who is not signed in, on a closed board, with no link in hand
 * (no invitation, no password reset), used to land straight on the sign-in form. Now they see
 * what Brief! is first.
 *
 * The one thing on this page that moves is the thing Brief! is about: the hero holds a real
 * composer with the 255-character ruler, so a visitor feels the limit by typing before they read
 * a word about it. Everything else is quiet: one typeface for reading (the serif the posts are
 * set in), one for the interface, the same emerald as the app.
 *
 * With BRIEF_SIGNUP=open the main button is "Start a board"; otherwise sign-up is by invitation
 * and the page says so, with "Sign in" as the only way in.
 */

type Props = {
  server: ServerInfo;
  onStart: () => void;
  onSignIn: () => void;
};

const OPENING_POST =
  "Dinner moved to Thursday, 7pm at Rosa's. @maya can you book for eight? Bring the photos from the lake if you have them.";

/** A few posts as they look on a board, set in the reading face like the real thing. */
const SAMPLE_POSTS: { author: string; when: string; text: string }[] = [
  {
    author: "dele",
    when: "9:12",
    text: "Shipped the new invoice template. If a client asks why the logo moved, that was me. Old one is in Drafts.",
  },
  {
    author: "maya",
    when: "9:40",
    text: "@dele looks good. Can we keep the payment terms on page one? Two clients missed them last month.",
  },
  {
    author: "sam",
    when: "10:05",
    text: "Standup's off tomorrow, I'm at the dentist. Post your one thing here instead and I'll read them all by noon.",
  },
];

export function Landing({ server, onStart, onSignIn }: Props) {
  const [draft, setDraft] = useState(OPENING_POST);
  const draftId = useId();
  const length = [...draft].length;
  const over = length - MAX_MESSAGE_LENGTH;
  const signupOpen = server.signup === "open";

  const primary = signupOpen ? (
    <button type="button" className="btn btn-primary landing-cta" onClick={onStart}>
      Start a board
    </button>
  ) : (
    <button type="button" className="btn btn-primary landing-cta" onClick={onSignIn}>
      Sign in
    </button>
  );

  return (
    <div className="landing">
      <header className="landing-bar">
        <a className="landing-mark" href="#/" aria-label="Brief!, home">
          Brief!
        </a>
        <nav className="landing-nav" aria-label="Site">
          <a href="/help/index.html">Help</a>
          <a href="/help/pricing.html">Pricing</a>
          {signupOpen && (
            <button type="button" className="btn btn-quiet" onClick={onSignIn}>
              Sign in
            </button>
          )}
        </nav>
      </header>

      <main>
        <section className="landing-hero" aria-labelledby="landing-title">
          <div className="landing-hero-text">
            <h1 id="landing-title" className="landing-title">
              Say it in 255.
            </h1>
            <p className="landing-lede">
              A private message board for your team, your family or your club. Every post fits in 255 characters, so every post gets read.
            </p>
            <div className="landing-actions">
              {primary}
              {signupOpen ? (
                <p className="landing-aside">Free during early access. No card needed.</p>
              ) : (
                <p className="landing-aside">
                  Joining is by invitation for now. If someone on Brief! invited you, open the link in their email.
                </p>
              )}
            </div>
          </div>

          <div className="landing-try">
            <label className="landing-try-label" htmlFor={draftId}>
              Try the limit
            </label>
            <div className="landing-composer" data-over={over > 0 || undefined}>
              <textarea
                id={draftId}
                value={draft}
                rows={5}
                spellCheck={false}
                onChange={(event) => setDraft(event.target.value)}
                aria-describedby={`${draftId}-count`}
              />
              <Ruler length={length} />
              {/* Announced only near and past the limit, not at every keystroke. */}
              <p className="landing-count" id={`${draftId}-count`} aria-live={length >= MAX_MESSAGE_LENGTH - 25 ? "polite" : "off"}>
                {over > 0
                  ? `${over} over. On Brief! you'd trim it before posting.`
                  : length === 0
                    ? "Type anything. The ruler fills as you go."
                    : `${length} of ${MAX_MESSAGE_LENGTH} characters`}
              </p>
            </div>
          </div>
        </section>

        <section className="landing-steps" aria-labelledby="landing-steps-title">
          <h2 id="landing-steps-title" className="landing-h2">
            Up and running in a minute
          </h2>
          <ol className="landing-step-list">
            <li>
              <h3>Start a board</h3>
              <p>Name it after the group: the design team, the Okafors, Thursday five-a-side. You run it.</p>
            </li>
            <li>
              <h3>Invite people</h3>
              <p>Send an invitation by email or share a link. Only the people you invite can read the board.</p>
            </li>
            <li>
              <h3>Post</h3>
              <p>Short posts, newest first. Mention someone with @ and they're told, on their phone if they like.</p>
            </li>
          </ol>
        </section>

        <section className="landing-sample" aria-labelledby="landing-sample-title">
          <div className="landing-sample-text">
            <h2 id="landing-sample-title" className="landing-h2">
              A board reads like a short letter
            </h2>
            <p>
              No threads to dig through and no wall of text. The limit makes people say the useful part first, and the whole board stays
              readable over a coffee.
            </p>
          </div>
          <figure className="landing-board" aria-label="An example board">
            <figcaption className="landing-board-name">Studio team</figcaption>
            <ol>
              {SAMPLE_POSTS.map((post) => (
                <li key={post.author + post.when} className="landing-post">
                  <p className="landing-post-meta">
                    <span className="landing-post-author">{post.author}</span>
                    <span className="landing-post-time">{post.when}</span>
                  </p>
                  <p className="landing-post-text">
                    {post.text.split(/(@\w+)/).map((part, index) =>
                      part.startsWith("@") ? (
                        <span key={index} className="mention">
                          {part}
                        </span>
                      ) : (
                        part
                      ),
                    )}
                  </p>
                </li>
              ))}
            </ol>
          </figure>
        </section>

        <section className="landing-who" aria-labelledby="landing-who-title">
          <h2 id="landing-who-title" className="landing-h2">
            Made for small groups that talk every day
          </h2>
          <dl className="landing-who-list">
            <div>
              <dt>Small teams</dt>
              <dd>Updates, decisions and quick questions in one place, without another chat app pinging all day.</dd>
            </div>
            <div>
              <dt>Families</dt>
              <dd>Plans, pick-ups and photos-to-bring, readable by grandparents and teenagers alike.</dd>
            </div>
            <div>
              <dt>Clubs and classes</dt>
              <dd>Fixtures, rooms and reminders. Members join with a link; nobody else can see the board.</dd>
            </div>
          </dl>
        </section>

        <section className="landing-close" aria-labelledby="landing-close-title">
          <h2 id="landing-close-title" className="landing-close-title">
            {signupOpen ? "Start your board today." : "Already invited? Sign in."}
          </h2>
          <p>
            Free during early access, with every feature. Paid plans will be announced at least 30 days before they start, and nothing is
            ever charged without you choosing a plan. <a href="/help/pricing.html">About pricing</a>
          </p>
          {primary}
        </section>
      </main>

      <footer className="landing-foot">
        <p>
          <a href="/help/index.html">Help</a>
          <a href="/help/faq.html">FAQ</a>
          <a href="/terms.html">Terms</a>
          <a href="/privacy.html">Privacy</a>
          <a href="/docs/index.html">API docs</a>
        </p>
        <p className="landing-maker">
          Brief! is made by OneTechly in Albany, New York. Also from OneTechly:{" "}
          <a href="https://pixelperfectapi.net" target="_blank" rel="noopener noreferrer">
            PixelPerfect
          </a>
          , a screenshot API for developers.
        </p>
      </footer>
    </div>
  );
}
