import React, { useState } from "react";
import ReactDOM from "react-dom/client";
import "@fontsource-variable/schibsted-grotesk";
import "@fontsource-variable/source-serif-4";
import "@fontsource-variable/source-serif-4/wght-italic.css";
import "./styles.css";
import App from "./App";

/**
 * 3.1: changing boards starts the app afresh on the new board, as a reload would, but without
 * leaving the page. App is keyed on a counter: a new key gives a new App, with every list, count
 * and form of the old board gone. A mailed link the page was opened with is handled by the first
 * App only (`fresh`), so changing boards never uses it a second time.
 */
function Root() {
  const [generation, setGeneration] = useState(0);
  const [greeting, setGreeting] = useState<string | null>(null);
  return (
    <App
      key={generation}
      fresh={generation === 0}
      greeting={greeting}
      onSwitchBoard={(next) => {
        setGreeting(next);
        setGeneration((current) => current + 1);
      }}
    />
  );
}

ReactDOM.createRoot(document.getElementById("root")!).render(
  <React.StrictMode>
    <Root />
  </React.StrictMode>,
);

// The service worker (public/sw.js) keeps a copy of the app's own files, so the installed app
// opens at once and still opens without a connection. It is registered only in the built app:
// during development it would serve yesterday's files while you edit today's. Browsers allow
// service workers on https:// and on localhost, and nowhere else.
if (import.meta.env.PROD && "serviceWorker" in navigator) {
  window.addEventListener("load", () => {
    navigator.serviceWorker.register("/sw.js").catch(() => {
      /* without it the app works as before; it just cannot be opened offline */
    });
  });
}
