import { useEffect, useId, useRef, useState } from "react";
import type { ReactNode } from "react";
import type { BoardSummary } from "../types";

/*
 * 3.2.1: the top of the app on a phone, for a member who is signed in.
 *
 * Until 3.2.0 a phone showed the desktop's side column first: the big "Brief!", the member's
 * name, the board list, "Leave this board", six buttons, the server status, four links and the
 * install note, so a board's posts began halfway down the second screen. Now a phone gets one
 * slim bar that stays at the top while scrolling:
 *
 *   Brief! •                         [Mentions 2] [Menu]
 *   [ Family Chat                                   v ]     (only with more than one board)
 *
 * Menu opens the rest in place, under the bar: the member's own pages, Sign out, "Leave this
 * board" (asked twice, as before), and the help and legal links. Mentions stays outside the
 * menu: it is what members open most. The dot after "Brief!" is the server status; its words
 * appear only when something is wrong.
 *
 * On a desktop none of this is shown (styles.css), and the side column stays as it was.
 */

export type MenuItem = { label: string; onSelect: () => void; current?: boolean };

type Props = {
  username: string;
  /** The member's address, with "(not confirmed)" when it is still waiting. */
  emailLine: string | null;
  loadState: "loading" | "ready" | "offline";
  /** The words for the status, read by screen readers and shown when it is not "online". */
  statusText: string;
  boards: BoardSummary[] | null;
  activeBoard: BoardSummary | null;
  onChooseBoard: (boardId: number) => void;
  unreadMentions: number;
  unreadLabel: string;
  onMentions: () => void;
  mentionsOpen: boolean;
  items: MenuItem[];
  /** "Leave this board", when the member may leave the board on screen. */
  leave: ReactNode;
  /**
   * Changes whenever the page or the board on screen changes, however that happened (a menu item,
   * leaving a board, the back gesture): the menu then closes (independent review of 3.2.1).
   */
  routeKey: string;
};

/** The width up to which the phone layout applies; the same number as in styles.css. */
const PHONE_QUERY = "(max-width: 880px)";

export function PhoneBar({
  username,
  emailLine,
  loadState,
  statusText,
  boards,
  activeBoard,
  onChooseBoard,
  unreadMentions,
  unreadLabel,
  onMentions,
  mentionsOpen,
  items,
  leave,
  routeKey,
}: Props) {
  const [open, setOpen] = useState(false);
  const menuId = useId();
  const menuButton = useRef<HTMLButtonElement>(null);
  const firstItem = useRef<HTMLButtonElement>(null);
  const panel = useRef<HTMLDivElement>(null);
  const top = useRef<HTMLDivElement>(null);

  // A new page or board closes the menu, whatever caused it.
  useEffect(() => {
    setOpen(false);
  }, [routeKey]);

  // Turning a tablet past 880 pixels hides the bar: the menu closes with it.
  useEffect(() => {
    const query = window.matchMedia(PHONE_QUERY);
    const onChange = () => {
      if (!query.matches) setOpen(false);
    };
    query.addEventListener("change", onChange);
    return () => query.removeEventListener("change", onChange);
  }, []);

  // The bar's height, for styles.css: anchors and focused posts scroll to just under it, and the
  // open menu fits the rest of the screen.
  useEffect(() => {
    const element = top.current;
    if (!element || typeof ResizeObserver === "undefined") return;
    const root = document.documentElement;
    const observer = new ResizeObserver(() => {
      // The closed bar's height: the open menu is not counted, or the page would jump.
      const bar = element.querySelector(".phone-bar")?.getBoundingClientRect().height ?? 0;
      const board = element.querySelector(".phone-board")?.getBoundingClientRect().height ?? 0;
      root.style.setProperty("--phone-bar-h", `${Math.ceil(bar + board + 1)}px`);
    });
    observer.observe(element);
    return () => {
      observer.disconnect();
      root.style.removeProperty("--phone-bar-h");
    };
  }, []);

  // Opening moves the keyboard into the menu; Escape or a tap outside closes it again.
  useEffect(() => {
    if (!open) return;
    firstItem.current?.focus();
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        setOpen(false);
        menuButton.current?.focus();
      }
    };
    const onPointer = (event: PointerEvent) => {
      const target = event.target as Node;
      if (!panel.current?.contains(target) && !menuButton.current?.contains(target)) setOpen(false);
    };
    document.addEventListener("keydown", onKey);
    document.addEventListener("pointerdown", onPointer);
    return () => {
      document.removeEventListener("keydown", onKey);
      document.removeEventListener("pointerdown", onPointer);
    };
  }, [open]);

  function choose(item: MenuItem) {
    setOpen(false);
    menuButton.current?.focus(); // the item is about to disappear: keep the keyboard on the bar
    item.onSelect();
  }

  const manyBoards = boards !== null && boards.length > 1;

  return (
    <div ref={top} className="phone-top">
      <header className="phone-bar">
        <a
          className="phone-mark"
          href="#/"
          aria-label="Brief!, home"
          onClick={() => setOpen(false)}
        >
          Brief!
        </a>
        {/* Not a live region: it changes on every page, and the toast already reports a lost connection. */}
        <span className="phone-status" data-state={loadState}>
          <span className="status-dot" aria-hidden="true" />
          <span className={loadState === "ready" ? "visually-hidden" : "phone-status-text"}>{statusText}</span>
        </span>
        <span className="phone-bar-actions">
          <button
            type="button"
            className="btn btn-quiet phone-btn"
            aria-current={mentionsOpen ? "page" : undefined}
            onClick={() => {
              setOpen(false);
              onMentions();
            }}
          >
            Mentions
            {unreadMentions > 0 && (
              <span className="badge">
                <span aria-hidden="true">{unreadLabel}</span>
                <span className="visually-hidden">, {unreadLabel} new</span>
              </span>
            )}
          </button>
          <button
            ref={menuButton}
            type="button"
            className="btn btn-quiet phone-btn"
            aria-expanded={open}
            aria-controls={menuId}
            onClick={() => setOpen((was) => !was)}
          >
            Menu
          </button>
        </span>
      </header>

      {manyBoards && boards && (
        <div className="phone-board">
          <label className="visually-hidden" htmlFor={`${menuId}-board`}>
            Board
          </label>
          <select
            id={`${menuId}-board`}
            value={activeBoard?.board_id ?? ""}
            onChange={(event) => {
              setOpen(false);
              onChooseBoard(Number(event.target.value));
            }}
          >
            {boards.map((board) => (
              <option key={board.board_id} value={board.board_id}>
                {board.name}
              </option>
            ))}
          </select>
        </div>
      )}

      <div ref={panel} id={menuId} className="phone-menu" hidden={!open}>
        <p className="phone-menu-me">
          Signed in as <strong>{username}</strong>
          {emailLine && <span className="phone-menu-email">{emailLine}</span>}
        </p>
        <nav aria-label="Menu">
          <ul className="phone-menu-list">
            {items.map((item, index) => (
              <li key={item.label}>
                <button
                  ref={index === 0 ? firstItem : undefined}
                  type="button"
                  className="phone-menu-item"
                  aria-current={item.current ? "page" : undefined}
                  onClick={() => choose(item)}
                >
                  {item.label}
                </button>
              </li>
            ))}
          </ul>
        </nav>
        {leave && <div className="phone-menu-leave">{leave}</div>}
        <p className="phone-menu-links">
          <a href="/help/index.html">Help</a>
          <a href="/terms.html">Terms</a>
          <a href="/privacy.html">Privacy</a>
          <a href="/docs/index.html">API docs</a>
        </p>
      </div>
    </div>
  );
}
