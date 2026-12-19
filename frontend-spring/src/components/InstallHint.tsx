import { useEffect, useState } from "react";
import { isSamsungInternetOnAndroid, openInChromeLink } from "../lib/browser";
import { isInstalledApp } from "../lib/session";

/**
 * The event Chrome, Edge and Android browsers send when a site can be installed as an app.
 * It is not in TypeScript's standard list of events, so its shape is declared here.
 */
interface BeforeInstallPromptEvent extends Event {
  prompt: () => Promise<void>;
  userChoice: Promise<{ outcome: "accepted" | "dismissed" }>;
}

function isIphoneOrIpad(): boolean {
  const agent = window.navigator.userAgent;
  // An iPad can report itself as a Mac; the touch screen gives it away.
  return /iPhone|iPad|iPod/.test(agent) || (agent.includes("Macintosh") && window.navigator.maxTouchPoints > 1);
}

/**
 * Offers to put Brief! on the home screen or desktop, where the browser makes that possible.
 *
 *   Chrome, Edge, Android: the browser announces "this can be installed"; a button then opens
 *                          the browser's own install dialog.
 *   iPhone and iPad:       Safari has no such dialog, so the two taps are spelled out.
 *   Samsung Internet:      (2.9.1) its installer is blocked by Play Protect on recent Android, so
 *                          it is not offered (index.html gives Samsung Internet no manifest);
 *                          on Android the hint opens Brief! in Chrome instead, which installs it
 *                          cleanly. Also in a copy installed from Samsung Internet before 2.9.1.
 *   Already installed, or a browser that cannot install: nothing is shown.
 *
 * Installing needs https:// (or localhost). On a plain http:// address the browser never
 * makes the offer, and this component stays empty.
 */
/** 3.2.1: "Not now" hides the note on this device for good (a member who wants it later finds it in Help). */
const DISMISSED_KEY = "brief.installHint.dismissed";

function wasDismissed(): boolean {
  try {
    return window.localStorage.getItem(DISMISSED_KEY) === "1";
  } catch {
    return false; // storage may be off (private browsing): the note simply shows
  }
}

export function InstallHint() {
  const [offer, setOffer] = useState<BeforeInstallPromptEvent | null>(null);
  const [installed, setInstalled] = useState(() => isInstalledApp());
  const [dismissed, setDismissed] = useState(wasDismissed);

  function dismiss() {
    try {
      window.localStorage.setItem(DISMISSED_KEY, "1");
    } catch {
      // not kept: it comes back on the next visit, which is harmless
    }
    setDismissed(true);
  }

  const notNow = (
    <>
      {" "}
      <button type="button" className="link install-dismiss" onClick={dismiss}>
        Not now
      </button>
    </>
  );

  useEffect(() => {
    const onOffer = (event: Event) => {
      event.preventDefault(); // keep the browser's own banner away; the button below replaces it
      setOffer(event as BeforeInstallPromptEvent);
    };
    const onInstalled = () => {
      setOffer(null);
      setInstalled(true);
    };
    window.addEventListener("beforeinstallprompt", onOffer);
    window.addEventListener("appinstalled", onInstalled);
    return () => {
      window.removeEventListener("beforeinstallprompt", onOffer);
      window.removeEventListener("appinstalled", onInstalled);
    };
  }, []);

  if (dismissed) return null;

  // First, and even in an installed copy: Samsung Internet's installer builds the package Play
  // Protect blocks. A member who installed Brief! from it before is told how to get Chrome's.
  if (isSamsungInternetOnAndroid() && window.isSecureContext) {
    return (
      <p className="install">
        {installed ? "For an app that stays up to date, install Brief! from Chrome: " : "To install Brief! on this phone, "}
        <a className="link" href={openInChromeLink()}>
          open it in Chrome
        </a>
        , sign in there, then choose Install. (Samsung Internet's installer is blocked by Play Protect on recent Android.)
        {notNow}
      </p>
    );
  }

  if (installed) return null;

  if (offer) {
    return (
      <p className="install">
        <button
          type="button"
          className="link"
          onClick={() => {
            offer.prompt().catch(() => setOffer(null)); // an offer already used elsewhere is refused
            void offer.userChoice.finally(() => setOffer(null)); // the browser allows each offer to be used once
          }}
        >
          Install Brief! on this device
        </button>
        {notNow}
      </p>
    );
  }

  if (isIphoneOrIpad() && window.isSecureContext) {
    return (
      <p className="install">
        To install Brief! here: tap Share, then Add to Home Screen.
        {notNow}
      </p>
    );
  }

  return null;
}
