import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { ApiError, NetworkError, api, chooseBoard } from "./api";
import { AuthPanel } from "./components/AuthPanel";
import { Composer } from "./components/Composer";
import { AccountPanel } from "./components/AccountPanel";
import { ApprovalPanel } from "./components/ApprovalPanel";
import { EmailStatus } from "./components/EmailStatus";
import { InvitePanel } from "./components/InvitePanel";
import { JoinBoardCard } from "./components/JoinBoardCard";
import { Landing } from "./components/Landing";
import { OperatorPanel } from "./components/OperatorPanel";
import { PhoneBar } from "./components/PhoneBar";
import { useMediaQuery } from "./lib/media";
import type { MenuItem } from "./components/PhoneBar";
import { LeaveBoard } from "./components/LeaveBoard";
import { NewBoardPanel } from "./components/NewBoardPanel";
import type { OpenInvitation } from "./components/AuthPanel";
import { InstallHint } from "./components/InstallHint";
import { MessageItem } from "./components/MessageItem";
import { NotificationsCard } from "./components/NotificationsCard";
import { type PushState, forgetPushOnThisDevice, pushState } from "./lib/push";
import { takeBoardParam, takeMailedLink } from "./lib/links";
import { mentionsName } from "./lib/richText";
import {
  SESSION_KEY,
  loadBoardChoice,
  loadSeenMentionId,
  loadSession,
  pushOfferAnswered,
  replaceStoredToken,
  saveBoardChoice,
  saveSeenMentionId,
  savePushOfferAnswered,
  saveSession,
} from "./lib/session";
import type { BoardSummary, Message, MessagePage, Profile, PublicAccount, ServerInfo, Session } from "./types";
import { PanelBusy, type BusyCounter } from "./lib/panelBusy";

/** Which list of posts is on screen. Kept in the URL hash so a view can be linked and reloaded. */
type View =
  | { kind: "all" }
  | { kind: "user"; accountId: number }
  | { kind: "mentions" }
  | { kind: "invite" } // the board owner's "Invite people" (2.5)
  | { kind: "account" } // "Your account", with deletion (2.5)
  | { kind: "new-board" } // 3.1: "New board"
  | { kind: "operator" }; // 3.2: the operator page

function viewFromHash(hash: string): View {
  if (hash === "#/mentions") return { kind: "mentions" };
  if (hash === "#/invite") return { kind: "invite" };
  if (hash === "#/account") return { kind: "account" };
  if (hash === "#/new-board") return { kind: "new-board" };
  if (hash === "#/operator") return { kind: "operator" };
  const match = /^#\/u\/(\d+)$/.exec(hash);
  return match ? { kind: "user", accountId: Number(match[1]) } : { kind: "all" };
}

function newestFirst(a: Message, b: Message): number {
  return b.time_posted_epoch - a.time_posted_epoch || b.message_id - a.message_id;
}

type LoadState = "loading" | "ready" | "offline";

/** The posts on screen, and whether the server has older ones that are not loaded yet. */
type Feed = { items: Message[]; hasMore: boolean };

const EMPTY_FEED: Feed = { items: [], hasMore: false };

/** How many posts are asked for at a time. */
const PAGE_SIZE = 10;

/** How many mentions are asked for at a time. */
const MENTION_PAGE_SIZE = 20;

/**
 * Folds a freshly read newest page into what is already on screen.
 * Posts inside the page's id range are replaced by the page (so edits and deletions show up);
 * older posts that were loaded earlier with "Show older posts" are kept.
 */
function mergeNewestPage(feed: Feed, page: MessagePage): Feed {
  const onScreen = new Set(feed.items.map((m) => m.message_id));
  const overlaps = page.items.some((m) => onScreen.has(m.message_id));
  // Start over from the page alone when it is the whole list, or when it shares no post with the
  // screen: then more than a page of new posts arrived, and keeping the old ones would hide a gap.
  if (!page.hasMore || !overlaps) return { items: [...page.items].sort(newestFirst), hasMore: page.hasMore };

  const oldestInPage = Math.min(...page.items.map((m) => m.message_id));
  const olderOnScreen = feed.items.filter((m) => m.message_id < oldestInPage);
  return {
    items: [...page.items, ...olderOnScreen].sort(newestFirst),
    hasMore: olderOnScreen.length > 0 ? feed.hasMore : true,
  };
}

/** Whether this browser may show desktop notifications. "unsupported" covers old browsers and plain-http pages. */
type AlertPermission = NotificationPermission | "unsupported";

function currentAlertPermission(): AlertPermission {
  return "Notification" in window ? Notification.permission : "unsupported";
}

/** How often the feed and the mentions are re-read from the server. */
const POLL_INTERVAL_MS = 15_000;

/** True while developing: the page comes from this computer or the home network, not from the deployed site. */
const onOwnMachine = /^(localhost$|127\.|10\.|192\.168\.)/.test(window.location.hostname);

/**
 * A link from an email this page was opened with (see lib/links.ts), read once when the app
 * starts. Reading it here, outside the component, means it is read exactly once: React may
 * run a component's own start-up code twice while developing. 3.1: only the first App uses it
 * (`fresh`); the App that a change of board starts has no link.
 */
const openedWith = takeMailedLink();

/** 3.1: the board a mention notification opened the app on (/?board=<id>), read once like the link above. */
const openedOnBoard = takeBoardParam();

/** The one request that uses a confirmation link. Kept here so that it, too, is made exactly once. */
let confirming: Promise<"confirmed" | "changed" | "refused" | "unreachable"> | null = null;

function confirmAddress(secret: string): Promise<"confirmed" | "changed" | "refused" | "unreachable"> {
  confirming ??= api.verifyEmail(secret).then(
    // 2.9: "changed", the link at a new address finished a change of address.
    (done) => (done === "first" ? ("confirmed" as const) : done),
    (problem) => (problem instanceof NetworkError ? ("unreachable" as const) : ("refused" as const)),
  );
  return confirming;
}

/** A message at the top of the page that stays until it is dismissed (a toast is gone in three seconds). */
type PageNotice = { text: string; tone: "good" | "bad" };

type AppProps = {
  /** True for the App the page started with; false for one started by a change of board (3.1). */
  fresh: boolean;
  /** Said once when this App starts: what a change of board did (3.1). */
  greeting: string | null;
  /** Starts the app afresh on the board just saved as the member's choice (3.1, see main.tsx). */
  onSwitchBoard: (greeting: string) => void;
};

export default function App({ fresh, greeting, onSwitchBoard }: AppProps) {
  const mailedLink = fresh ? openedWith : null;
  const [session, setSession] = useState<Session | null>(() => loadSession());
  /**
   * 3.1: the board chosen on this device, sent with every request (api.chooseBoard); null leaves
   * it to the server, which then uses the member's first board. Set before the first request.
   */
  const [chosenBoard, setChosenBoard] = useState<number | null>(() => {
    const member = loadSession();
    if (member === null) {
      chooseBoard(null);
      return null;
    }
    if (fresh && openedOnBoard !== null) saveBoardChoice(member.account_id, openedOnBoard);
    const choice = loadBoardChoice(member.account_id);
    chooseBoard(choice);
    return choice;
  });
  /** 3.1: the boards the signed-in member is on (GET /boards); null until known, or from an older server. */
  const [boards, setBoards] = useState<BoardSummary[] | null>(null);
  /** 3.1: the board list has answered (or the server has no boards): the board on screen is certain. */
  const [boardsSettled, setBoardsSettled] = useState(() => loadSession() === null);
  /** What the server said about itself (GET /health); null until it has answered. */
  const [server, setServer] = useState<ServerInfo | null>(null);
  const serverKnown = useRef<ServerInfo | null>(null);
  /** The signed-in member's own account, from a server that has email (2.4); null otherwise. */
  const [profile, setProfile] = useState<Profile | null>(null);
  /** The secret of a password link the page was opened with, until it is used or put aside. */
  const [resetSecret, setResetSecret] = useState<string | null>(mailedLink?.kind === "reset" ? mailedLink.secret : null);
  const [pageNotice, setPageNotice] = useState<PageNotice | null>(null);
  /** 2.9: the secret of an approval link the page was opened with, until its panel is closed. */
  const [approveSecret, setApproveSecret] = useState<string | null>(mailedLink?.kind === "approve" ? mailedLink.secret : null);
  /** 2.7: counts up on Refresh and on every poll, so "Invite people" re-reads its list (a bounce arrives seconds after sending). */
  const [inviteTick, setInviteTick] = useState(0);
  /**
   * 2.9.2: counts up on Refresh only. The open panel (Invite people, Your account) is keyed on it, so
   * Refresh starts it afresh like reloading the page: "Invitation sent to ...", a shared link, a
   * half-typed form are cleared, and its lists are read again. (Polling must not do this.)
   */
  const [panelGeneration, setPanelGeneration] = useState(0);
  /** 2.9.2: how many cards of the open panel are in the middle of an action (see lib/panelBusy.ts). */
  const panelBusy = useRef<BusyCounter>({ count: 0 });
  /** An invitation link this page was opened with, once the server has said it still works (2.5). */
  const [invitation, setInvitation] = useState<OpenInvitation | null>(null);
  const [view, setView] = useState<View>(() => viewFromHash(window.location.hash));
  /**
   * 3.2: a visitor left the front page through one of its buttons: the form to open on. Null while
   * the front page is shown (or has nothing to do with this visit).
   */
  const [entry, setEntry] = useState<"signin" | "register" | null>(null);
  /** 3.2.1: the phone layout's width; the same number as in styles.css. */
  const narrow = useMediaQuery("(max-width: 880px)");
  const [feed, setFeed] = useState<Feed>(EMPTY_FEED);
  const [loadingOlder, setLoadingOlder] = useState(false);
  const [accounts, setAccounts] = useState<PublicAccount[]>([]);
  const [loadState, setLoadState] = useState<LoadState>("loading");
  const [toast, setToast] = useState<string | null>(null);
  const [newId, setNewId] = useState<number | null>(null);
  /** Posts that mention the signed-in member: the newest page, plus older ones loaded on request. */
  const [mentionFeed, setMentionFeed] = useState<Feed>(EMPTY_FEED);
  const [loadingOlderMentions, setLoadingOlderMentions] = useState(false);
  const [seenMentionId, setSeenMentionId] = useState(0);
  const [alertPermission, setAlertPermission] = useState<AlertPermission>(currentAlertPermission);
  /**
   * Notifications on this device (2.8), once known. While they are on, the service worker shows
   * every mention, so the page does not show its own desktop alert as well.
   */
  const [pushHere, setPushHere] = useState<PushState | null>(null);
  const pushOnHere = useRef(false);
  /** 2.9: the notifications offer on the board may still be shown to this member in this browser. */
  const [pushOfferOpen, setPushOfferOpen] = useState(false);
  const notePushState = useCallback((state: PushState) => {
    setPushHere(state);
    pushOnHere.current = state === "on";
  }, []);

  // Whether notifications are on here is known at once after signing in, not only once the Mentions
  // page or Your account has been opened: until then the page would show its own desktop alert as
  // well as the notification (independent review of 2.8.0).
  const myPushToken = server?.push ? session?.token : undefined;
  useEffect(() => {
    if (!myPushToken) return;
    let current = true;
    void pushState(myPushToken).then((state) => current && notePushState(state));
    return () => {
      current = false;
    };
  }, [myPushToken, notePushState]);

  // Another tab of this browser signed in again, or was given a new token by "Sign out everywhere
  // else": use the same session here.
  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key !== SESSION_KEY || event.newValue === null) return;
      const stored = loadSession();
      setSession((current) =>
        current && stored && stored.account_id === current.account_id && stored.token !== current.token ? stored : current,
      );
    };
    window.addEventListener("storage", onStorage);
    return () => window.removeEventListener("storage", onStorage);
  }, []);
  const toastTimer = useRef<number>();
  /** Highest mention id received so far; null until the first load, so old mentions never raise an alert. */
  const newestMentionId = useRef<number | null>(null);

  const messages = feed.items;
  const mentions = mentionFeed.items;
  const names = useMemo(() => new Map(accounts.map((a) => [a.account_id, a.username])), [accounts]);
  // Lower case: since 2.3 the server treats "Maya" and "maya" as the same name.
  const takenUsernames = useMemo(() => new Set(accounts.map((a) => a.username.toLowerCase())), [accounts]);
  const viewedAccountId = view.kind === "user" ? view.accountId : null;
  /** The list on screen right now, readable from inside a request that started earlier. */
  const currentList = useRef(viewedAccountId);
  currentList.current = viewedAccountId;
  /** Whose posts `feed` holds: null = everyone's, a number = that member's, undefined = nothing loaded yet. */
  const loadedList = useRef<number | null | undefined>(undefined);
  const myId = session?.account_id ?? null;
  /** Who is signed in right now, readable from inside a request that started earlier. */
  const currentMember = useRef(myId);
  currentMember.current = myId;
  const myName = session?.username ?? null;
  /** The login token, sent with every read: a closed board (2.4) shows its posts to members only. */
  const myToken = session?.token;
  const unreadMentions = mentions.filter((m) => m.message_id > seenMentionId).length;
  // Every loaded mention is unread and the server has more: the true number is at least this.
  const unreadLabel =
    unreadMentions > 0 && unreadMentions === mentions.length && mentionFeed.hasMore ? `${unreadMentions}+` : String(unreadMentions);
  const mentionIds = useMemo(() => new Set(mentions.map((m) => m.message_id)), [mentions]);
  /** The oldest mention that has been loaded. For posts older than this, the server's list is not known here. */
  const oldestMentionId = useMemo(() => (mentions.length ? Math.min(...mentions.map((m) => m.message_id)) : 0), [mentions]);

  /** True if this post names the signed-in member. */
  function mentionsMe(message: Message): boolean {
    if (mentionIds.has(message.message_id)) return true;
    // Older than everything loaded, with more mentions still on the server: apply the server's own rule here.
    const beyondLoaded = mentionFeed.hasMore && message.message_id < oldestMentionId;
    return beyondLoaded && myName !== null && message.posted_by !== myId && mentionsName(message.message_text, myName);
  }

  const notify = useCallback((text: string) => {
    setToast(text);
    window.clearTimeout(toastTimer.current);
    toastTimer.current = window.setTimeout(() => setToast(null), 3200);
  }, []);

  // 3.1: what a change of board did, said once by the App it started.
  useEffect(() => {
    if (greeting) notify(greeting);
    // Once, when this App starts: a greeting belongs to the change of board that started it.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  /** Asks the server what it is like, and remembers the answer. Throws if it cannot be reached. */
  const loadServer = useCallback(async (): Promise<ServerInfo> => {
    const info = await api.serverInfo();
    serverKnown.current = info;
    // Keep the object already in use when nothing changed, so that nothing which depends on it starts over.
    setServer((known) =>
      known !== null &&
      known.passwordPolicy === info.passwordPolicy &&
      known.email === info.email &&
      known.board === info.board &&
      known.sessions === info.sessions &&
      known.push === info.push
        ? known
        : info,
    );
    return info;
  }, []);

  /** A closed board, seen signed out: there is nothing to list, and nothing is asked for. */
  const showClosedBoard = useCallback(() => {
    loadedList.current = undefined;
    setAccounts([]);
    setFeed(EMPTY_FEED);
    setLoadState("ready");
  }, []);

  const refresh = useCallback(async () => {
    try {
      // The app has to know whether the board is closed before a signed-out visitor asks for
      // posts: a closed board answers 401. Asked once; asked again each time while the answer is
      // "closed, and nobody is signed in", because then it is the only request there is.
      let info = serverKnown.current;
      if (info === null || (info.board === "closed" && myId === null)) info = await loadServer();
      if (currentMember.current !== myId) return; // someone signed in or out while this was loading
      if (info.board === "closed" && myId === null) return showClosedBoard();

      const [people, page] = await Promise.all([api.accounts(myToken), api.messagesPage(viewedAccountId, PAGE_SIZE, undefined, myToken)]);
      if (currentMember.current !== myId) return;
      if (currentList.current !== viewedAccountId) return; // the reader moved to another list while this was loading
      const sameList = loadedList.current === viewedAccountId;
      loadedList.current = viewedAccountId;
      setAccounts(people);
      // A different list replaces what is on screen; the same list is merged, so older posts already loaded stay.
      setFeed((current) => mergeNewestPage(sameList ? current : EMPTY_FEED, page));
      setLoadState("ready");
    } catch (problem) {
      // 3.1: a board this member is no longer on: the list of boards says which one to show instead.
      if (problem instanceof ApiError && problem.status === 403 && myId !== null) {
        void latestLoadBoards.current();
        setLoadState("ready"); // not "Connecting…" for good, should the list keep this board (review of 3.1.0)
        return;
      }
      if (problem instanceof ApiError && problem.status === 401) {
        // Only a closed board refuses to show posts. Either this session is no longer accepted
        // (it expired, or the password was changed), or the board was closed while this page was open.
        if (currentMember.current !== myId) return;
        if (myId !== null) return endSession("Your session ended. Sign in again.");
        try {
          if ((await loadServer()).board === "closed") return showClosedBoard();
        } catch {
          /* falls through to "not reachable" */
        }
      }
      setLoadState("offline");
    }
    // endSession is left out on purpose: it is a new function on every render and does the same thing each time.
  }, [viewedAccountId, myId, myToken, loadServer, showClosedBoard]);

  /**
   * Reads the signed-in member's own account (GET /me), which says whether an email address
   * is on file and confirmed. Older servers have no such address and are not asked.
   */
  const loadProfile = useCallback(async (): Promise<Profile | null> => {
    const info = serverKnown.current;
    if (session === null || info === null || info.email === "none") return null;
    try {
      const mine = await api.me(session.token);
      if (currentMember.current === session.account_id) setProfile(mine);
      return mine;
    } catch (problem) {
      // The server no longer accepts this session: it expired, or the password was changed elsewhere.
      if (problem instanceof ApiError && problem.status === 401 && currentMember.current === session.account_id) {
        endSession("Your session ended. Sign in again.");
      }
      return null;
    }
  }, [session]);

  /** The newest onSwitchBoard, for callbacks that must not start over when it changes. */
  const switchBoard = useRef(onSwitchBoard);
  switchBoard.current = onSwitchBoard;

  /**
   * 3.1: reads the boards the signed-in member is on. If the board chosen on this device is not
   * one of them any more, the app starts again on their first board. An older server has no
   * boards (404): the app then works as in 3.0, without a list.
   */
  const loadBoards = useCallback(async () => {
    if (session === null) {
      setBoards(null);
      setBoardsSettled(true);
      return;
    }
    let list: BoardSummary[];
    try {
      list = await api.boards(session.token);
    } catch (problem) {
      if (problem instanceof ApiError && (problem.status === 404 || problem.status === 405)) {
        setBoards(null);
        setBoardsSettled(true);
      }
      return; // a 401 is handled by the other reads, an unreachable server by the status line
    }
    if (currentMember.current !== session.account_id) return; // someone else signed in meanwhile
    const choice = loadBoardChoice(session.account_id);
    if (choice !== null && !list.some((board) => board.board_id === choice)) {
      saveBoardChoice(session.account_id, null);
      if (list.length > 0) {
        switchBoard.current(`That board isn't one of yours. This is ${list[0].name}.`);
        return;
      }
      chooseBoard(null); // on no board at all: stop naming one
      setChosenBoard(null);
    }
    setBoards(list);
    setBoardsSettled(true);
    if (choice === null && list.length > 0) {
      // The server chose the first board. Name it from now on, so that everything on screen is about one board.
      chooseBoard(list[0].board_id);
      setChosenBoard(list[0].board_id);
    }
  }, [session]);

  useEffect(() => {
    void loadBoards();
  }, [loadBoards]);
  /** The newest loadBoards, for code (refresh) that must not start over when it changes. */
  const latestLoadBoards = useRef(loadBoards);
  latestLoadBoards.current = loadBoards;

  /**
   * Reads the newest page of mentions of the signed-in member, and announces the ones that arrived
   * since the last read. Until 2.2 this fetched every mention ever received, every 15 seconds; now
   * it is one page, however long the history is.
   */
  const loadMentions = useCallback(async () => {
    if (myId === null) return;
    let page: MessagePage;
    try {
      page = await api.mentionsPage(myId, MENTION_PAGE_SIZE, undefined, myToken);
    } catch {
      return; // the status line already reports an unreachable server
    }
    if (currentMember.current !== myId) return; // someone else signed in while this was loading
    const list = page.items;
    const newest = list.reduce((max, m) => Math.max(max, m.message_id), 0);
    const previous = newestMentionId.current;
    newestMentionId.current = Math.max(newest, previous ?? 0);
    // Merged like the feed: the newest page replaces its range, older mentions already loaded stay.
    setMentionFeed((current) => mergeNewestPage(current, page));

    if (previous === null) return; // first load after signing in: show the count, do not alert
    const arrived = list.filter((m) => m.message_id > previous);
    if (arrived.length === 0) return;

    const latest = [...arrived].sort(newestFirst)[0];
    const who = names.get(latest.posted_by) ?? "Someone";
    const summary = arrived.length === 1 ? `${who} mentioned you` : `${arrived.length} new mentions`;
    notify(summary);
    // A desktop notification reaches people who are looking at another window.
    if (document.hidden && currentAlertPermission() === "granted" && !pushOnHere.current) {
      new Notification("Brief!", {
        body: `${summary}: ${latest.message_text}`,
        tag: "brief-mention",
      });
    }
  }, [myId, myToken, names, notify]);

  // Load when the view changes, and again whenever the tab regains focus.
  useEffect(() => {
    setLoadState("loading");
    void refresh();
    const onFocus = () => void refresh();
    window.addEventListener("focus", onFocus);
    return () => window.removeEventListener("focus", onFocus);
  }, [refresh]);

  // The member's own account: read after signing in (once the server has said what it is like),
  // and again when the tab regains focus, because the confirmation link usually opens in another tab.
  useEffect(() => {
    setProfile(null);
    if (session === null || server === null) return;
    void loadProfile();
    const onFocus = () => void loadProfile();
    window.addEventListener("focus", onFocus);
    return () => window.removeEventListener("focus", onFocus);
  }, [session, server, loadProfile]);

  // The page was opened from a confirmation link: use it, and say what happened.
  useEffect(() => {
    if (mailedLink?.kind !== "verify") return;
    let stillHere = true;
    void confirmAddress(mailedLink.secret).then((outcome) => {
      if (!stillHere) return;
      if (outcome === "changed") {
        // 2.9: the account already could post; only its address changed. Nothing else to say.
        setPageNotice({ text: "Your new email address is confirmed. Brief! uses it from now on.", tone: "good" });
        if (currentMember.current !== null)
          void (async () => {
            try {
              if (serverKnown.current === null) await loadServer(); // as below: the account is read once the server is known
            } catch {
              /* the status line reports an unreachable server */
            }
            await latestLoadProfile.current(); // Your account then shows the new address
          })();
        return;
      }
      if (outcome === "confirmed") {
        if (currentMember.current === null) {
          setPageNotice({
            text: "Your email address is confirmed. Sign in to post.",
            tone: "good",
          });
          return;
        }
        // Someone is signed in here. Usually it is the member whose link this was; on a shared
        // computer it can be someone else, and then "you can post now" would not be true for them.
        void (async () => {
          try {
            if (serverKnown.current === null) await loadServer(); // the account can only be read once the server has said what it is like
          } catch {
            /* the status line reports an unreachable server */
          }
          const mine = await latestLoadProfile.current();
          if (!stillHere) return;
          setPageNotice(
            mine !== null && !mine.can_post
              ? {
                  text: "That email address is confirmed. It belongs to a different account from the one signed in here.",
                  tone: "good",
                }
              : {
                  text: "Your email address is confirmed. You can post now.",
                  tone: "good",
                },
          );
        })();
      } else if (outcome === "refused") {
        const refused = {
          text: "That link has expired or was already used. Sign in: the page then says what to do next.",
          tone: "bad" as const,
        };
        if (currentMember.current === null) {
          setPageNotice(refused);
          return;
        }
        // 2.7: someone is signed in. An old link opened by a member whose address is already
        // confirmed is not a problem, and should not read like one (live test, October 20).
        void (async () => {
          try {
            if (serverKnown.current === null) await loadServer();
          } catch {
            /* the status line reports an unreachable server */
          }
          const mine = await latestLoadProfile.current();
          if (!stillHere) return;
          setPageNotice(
            mine !== null && mine.email_verified && mine.pending_email
              ? {
                  // 2.9: the link of a change of address that was cancelled, replaced or has expired.
                  text: `That link no longer works. Your account still uses ${mine.email}; to change it, start again in Your account.`,
                  tone: "bad",
                }
              : mine !== null && mine.email_verified
              ? {
                  text: "That link was already used. The address of the account signed in here is confirmed: there is nothing more to do.",
                  tone: "good",
                }
              : mine !== null && mine.email_bounced
                ? { text: "That confirmation link no longer works. Enter your address again below, and a new one is sent.", tone: "bad" }
                : mine !== null && mine.email !== null
                  ? { text: "That confirmation link has expired or was already used. Use “Send the link again” below.", tone: "bad" }
                  : refused,
          );
        })();
      } else {
        setPageNotice({
          text: "The server isn't responding, so the address could not be confirmed. Open the link in the mail again in a moment.",
          tone: "bad",
        });
      }
    });
    return () => {
      stillHere = false;
    };
    // Runs once: the link is read when the app starts, and loadServer never changes.
  }, [loadServer]);

  // The page was opened from an invitation link (2.5): ask the server who sent it, then open "Create account".
  useEffect(() => {
    if (mailedLink?.kind !== "invite") return;
    const secret = mailedLink.secret;
    let stillHere = true;
    api.lookupInvitation(secret).then(
      (info) => {
        if (!stillHere) return;
        // 3.1: signed in or not, the invitation is kept. Signed in, the board offers to join with
        // this account (JoinBoardCard); signed out, the form offers to create an account, or to
        // sign in first when the address already has one.
        setInvitation({ secret, info });
      },
      (problem) => {
        if (!stillHere) return;
        setPageNotice(
          problem instanceof NetworkError
            ? {
                text: "The server isn't responding, so the invitation could not be read. Open the link again in a moment.",
                tone: "bad",
              }
            : {
                text: "This invitation link no longer works: it was used, withdrawn, or it expired. Ask the person who invited you for a new one.",
                tone: "bad",
              },
        );
      },
    );
    return () => {
      stillHere = false;
    };
  }, []);

  // A different member (or nobody) is signed in: start their mention state from scratch.
  useEffect(() => {
    newestMentionId.current = null;
    setMentionFeed(EMPTY_FEED);
    setPushOfferOpen(myId !== null && !pushOfferAnswered(myId));
  }, [myId]);

  // 3.1: "read up to here" is kept per board.
  useEffect(() => {
    setSeenMentionId(myId === null ? 0 : loadSeenMentionId(myId, chosenBoard));
  }, [myId, chosenBoard]);

  // 2.9: notifications turned on (here or in Your account) answer the offer on the board for good.
  useEffect(() => {
    if (pushHere === "on" && myId !== null) savePushOfferAnswered(myId);
  }, [pushHere, myId]);

  // What a mailed link did was said to whoever was looking then. After signing in or out it is taken down.
  const noticeWasFor = useRef(myId);
  useEffect(() => {
    if (noticeWasFor.current !== myId) setPageNotice(null);
    noticeWasFor.current = myId;
  }, [myId]);

  // Keep the screen current without a page reload. The feed is only re-read while the tab is visible;
  // mentions are read even in the background, so a desktop alert can fire.
  const poll = useRef(() => {});
  poll.current = () => {
    if (!document.hidden) void refresh();
    void loadMentions();
    // While posting waits for the address to be confirmed, keep looking: the link is often opened on another device.
    if (profile !== null && !profile.can_post) void loadProfile();
    if (!document.hidden && view.kind === "invite") setInviteTick((tick) => tick + 1);
  };
  /** The newest loadProfile, for code that started before the member signed in. */
  const latestLoadProfile = useRef(loadProfile);
  latestLoadProfile.current = loadProfile;
  useEffect(() => {
    void loadMentions();
    const timer = window.setInterval(() => poll.current(), POLL_INTERVAL_MS);
    return () => window.clearInterval(timer);
    // Restart only when the signed-in member changes; poll.current always holds the latest functions.
  }, [myId]);

  // Opening the Mentions view marks everything in it as read.
  useEffect(() => {
    // 3.1: not before the board is certain, or "read" could be kept under another board's key.
    if (view.kind !== "mentions" || myId === null || mentions.length === 0 || !boardsSettled) return;
    const newest = mentions.reduce((max, m) => Math.max(max, m.message_id), 0);
    if (newest > seenMentionId) {
      setSeenMentionId(newest);
      saveSeenMentionId(myId, newest, chosenBoard);
    }
  }, [view.kind, myId, mentions, seenMentionId, chosenBoard, boardsSettled]);

  // Show the unread count in the browser tab, where it is visible from other tabs,
  // and on the icon of the installed app, where the system supports that.
  useEffect(() => {
    document.title = unreadMentions > 0 ? `(${unreadLabel}) Brief!` : "Brief!";
    const badge = navigator as Navigator & {
      setAppBadge?: (count?: number) => Promise<void>;
      clearAppBadge?: () => Promise<void>;
    };
    // Both calls can be missing (most browsers) or refused (no permission); neither matters to the page.
    if (unreadMentions > 0) void badge.setAppBadge?.(unreadMentions)?.catch(() => {});
    else void badge.clearAppBadge?.()?.catch(() => {});
  }, [unreadMentions, unreadLabel]);

  useEffect(() => {
    const onHashChange = () => setView(viewFromHash(window.location.hash));
    window.addEventListener("hashchange", onHashChange);
    return () => window.removeEventListener("hashchange", onHashChange);
  }, []);

  // 3.2: while the board on screen is suspended, ask now and then whether that was lifted.
  const onSuspendedBoard = boards?.find((board) => board.board_id === chosenBoard)?.suspended === true;
  useEffect(() => {
    if (!onSuspendedBoard) return;
    const timer = window.setInterval(() => void latestLoadBoards.current(), 60_000);
    return () => window.clearInterval(timer);
  }, [onSuspendedBoard]);
  // ... and once it is lifted, read the board again.
  const wasSuspended = useRef(false);
  useEffect(() => {
    if (wasSuspended.current && !onSuspendedBoard) void refresh();
    wasSuspended.current = onSuspendedBoard;
  }, [onSuspendedBoard, refresh]);

  function go(next: View) {
    window.location.hash = next.kind === "user" ? `#/u/${next.accountId}` : next.kind === "all" ? "#/" : `#/${next.kind}`;
  }

  async function turnOnAlerts() {
    if (!("Notification" in window)) return;
    setAlertPermission(await Notification.requestPermission());
  }

  /** Loads the next page: posts older than the oldest one on screen. */
  async function loadOlder() {
    if (loadingOlder || messages.length === 0) return;
    const oldest = Math.min(...messages.map((m) => m.message_id));
    setLoadingOlder(true);
    try {
      const page = await api.messagesPage(viewedAccountId, PAGE_SIZE, oldest, myToken);
      if (currentList.current !== viewedAccountId) return;
      setFeed((current) => {
        const onScreen = new Set(current.items.map((m) => m.message_id));
        const added = page.items.filter((m) => !onScreen.has(m.message_id));
        return {
          items: [...current.items, ...added].sort(newestFirst),
          hasMore: page.hasMore,
        };
      });
    } catch {
      notify("Older posts couldn't be loaded. Try again.");
    } finally {
      setLoadingOlder(false);
    }
  }

  /** Loads the next page of mentions: older than the oldest one on screen. */
  async function loadOlderMentions() {
    if (loadingOlderMentions || myId === null || mentions.length === 0) return;
    setLoadingOlderMentions(true);
    try {
      const page = await api.mentionsPage(myId, MENTION_PAGE_SIZE, oldestMentionId, myToken);
      if (currentMember.current !== myId) return;
      setMentionFeed((current) => {
        const onScreen = new Set(current.items.map((m) => m.message_id));
        const added = page.items.filter((m) => !onScreen.has(m.message_id));
        return {
          items: [...current.items, ...added].sort(newestFirst),
          hasMore: page.hasMore,
        };
      });
    } catch {
      notify("Older mentions couldn't be loaded. Try again.");
    } finally {
      setLoadingOlderMentions(false);
    }
  }

  function signedIn(next: Session, isNewAccount: boolean, stay: boolean) {
    if (isNewAccount) setInvitation(null); // used up
    // 3.1: the board this member last chose on this device, before anything is read for them.
    const choice = loadBoardChoice(next.account_id);
    chooseBoard(choice);
    setChosenBoard(choice);
    setBoards(null);
    setBoardsSettled(false);
    setSession(next);
    saveSession(next, stay);
    notify(isNewAccount ? `Account created. Welcome, ${next.username}.` : `Signed in as ${next.username}`);
    // Nothing is loaded here: the effects above run again by themselves, because who is signed in changed.
  }

  /** A password link was used (the password is new, every session is over) or put aside. */
  function resetClosed(passwordChanged: boolean) {
    setResetSecret(null);
    if (passwordChanged && session) {
      setSession(null);
      saveSession(null);
    }
  }

  function endSession(message: string, deliberate = false) {
    // "Sign out everywhere else" in another tab of this browser gave this session a new token there.
    // This tab's old token is then refused: take the new one instead of signing out (and of wiping
    // the other tab's sign-in and this device's notifications; independent review of 2.8.0).
    // Not when the member chose Sign out: that must sign out (independent review of 2.9.2).
    const stored = loadSession();
    if (!deliberate && session && stored && stored.account_id === session.account_id && stored.token !== session.token) {
      setSession(stored);
      return;
    }
    setSession(null);
    saveSession(null);
    chooseBoard(null); // 3.1: a visitor reads board 1
    setChosenBoard(null);
    setBoards(null);
    // 2.8: the next person to sign in on this device must not inherit its notifications.
    void forgetPushOnThisDevice();
    notePushState("off");
    notify(message);
  }

  /** "Sign out everywhere else" gave this device a new token for the same session (2.8). */
  function tokenRenewed(token: string) {
    setSession((current) => (current ? { ...current, token } : current));
    replaceStoredToken(token);
  }

  async function signOut() {
    if (session) {
      // The newest token of this session: another tab may have renewed it ("Sign out everywhere else",
      // a new password), and the old one would be refused, leaving the session alive on the server.
      const stored = loadSession();
      const token = stored && stored.account_id === session.account_id ? stored.token : session.token;
      try {
        await api.logout(token);
      } catch {
        /* signing out locally is enough */
      }
    }
    endSession("Signed out", true);
  }

  /**
   * 3.1: starts the app afresh on another board, opened at this view, saying this. The choice is
   * kept on this device, so the app reopens there next time.
   */
  function switchTo(boardId: number, hash: string, message: string) {
    if (session === null) return;
    saveBoardChoice(session.account_id, boardId);
    window.location.hash = hash;
    onSwitchBoard(message);
  }

  /** Shared handling for a failed write: tells the user what happened and what to do. */
  function explainWriteFailure(problem: unknown) {
    if (problem instanceof ApiError && problem.status === 401) {
      endSession("Your session ended. Sign in again.");
    } else if (problem instanceof ApiError && problem.status === 403) {
      // 403 has two meanings: the post is someone else's, or this account's address is not confirmed yet. Look which.
      void loadProfile().then((mine) =>
        notify(
          mine !== null && !mine.can_post
            ? "Confirm your email address first. The link is in your inbox."
            : "You can only change your own posts.",
        ),
      );
    } else if (problem instanceof NetworkError) {
      notify("The server isn't responding. Nothing was changed.");
    } else {
      notify("That didn't go through. Check the length and try again.");
    }
  }

  async function post(text: string): Promise<boolean> {
    if (!session) return false;
    try {
      const created = await api.createMessage(session, text);
      setNewId(created.message_id);
      if (viewedAccountId === null || viewedAccountId === session.account_id) {
        setFeed((current) => ({
          ...current,
          items: [created, ...current.items].sort(newestFirst),
        }));
      }
      notify("Posted");
      return true;
    } catch (problem) {
      explainWriteFailure(problem);
      return false;
    }
  }

  async function save(messageId: number, text: string): Promise<boolean> {
    if (!session) return false;
    try {
      const updated = await api.updateMessage(session, messageId, text);
      setFeed((current) => ({
        ...current,
        items: current.items.map((m) => (m.message_id === messageId ? updated : m)),
      }));
      notify("Saved");
      return true;
    } catch (problem) {
      explainWriteFailure(problem);
      return false;
    }
  }

  async function remove(messageId: number): Promise<void> {
    if (!session) return;
    try {
      await api.deleteMessage(session, messageId);
      setFeed((current) => ({
        ...current,
        items: current.items.filter((m) => m.message_id !== messageId),
      }));
      notify("Deleted");
      // That was the last post on screen but the server has older ones: fetch them rather than show "nothing here".
      if (messages.length === 1 && feed.hasMore) void refresh();
    } catch (problem) {
      explainWriteFailure(problem);
    }
  }

  /**
   * The pages that replace the list of posts: "Invite people" (for the owner) and "Your account"
   * (2.5), and "New board" (3.1, on a server that has boards).
   */
  const panel =
    session === null
      ? null
      : view.kind === "invite" && profile?.is_owner && !onSuspendedBoard
        ? "invite"
        : view.kind === "account"
          ? "account"
          : view.kind === "new-board" && boards !== null
            ? "new-board"
            : view.kind === "operator" && profile?.is_operator
              ? "operator"
              : null;
  /** 3.1: the board on screen, once the list of boards is known. */
  const activeBoard = boards?.find((board) => board.board_id === chosenBoard) ?? null;
  /** 3.1: a member on one board sees the app as before; with several, the board's name heads the page. */
  const manyBoards = boards !== null && boards.length > 1;

  /** True on a board that shows nothing to visitors who are not signed in. */
  const closedToMe = session === null && server?.board === "closed";
  /** Why the composer is switched off, or null. */
  const postingBlocked = profile !== null && !profile.can_post ? "Confirm your email address to post. The link is in your inbox." : null;
  const showingMentions = view.kind === "mentions" && session !== null;
  const shown = showingMentions ? mentions : messages;
  const viewedName = viewedAccountId === null ? null : (names.get(viewedAccountId) ?? `user ${viewedAccountId}`);
  const viewingSelf = session !== null && viewedAccountId === session.account_id;
  const heading =
    panel === "invite"
      ? manyBoards && activeBoard
        ? `Invite people to ${activeBoard.name}`
        : "Invite people"
      : panel === "account"
        ? "Your account"
        : panel === "new-board"
          ? "New board"
        : panel === "operator"
          ? "Operator"
        : showingMentions
          ? "Mentions of you"
          : closedToMe
            ? entry === "register" && server?.signup === "open" && invitation === null
              ? "Start a board"
              : "Members only"
            : session === null && server === null
              ? "Brief!" // not known yet whether a visitor may read here: promise nothing
              : viewedAccountId === null
                ? manyBoards && activeBoard
                  ? activeBoard.name
                  : "Everyone"
                : viewingSelf
                  ? "Your posts"
                  : `Posts by ${viewedName}`;

  /**
   * 3.2: the front page. For a visitor who is not signed in on a closed board and came without a
   * link (invitation, password reset, confirmation, approval): until 3.1 they met the sign-in
   * form; now they see what Brief! is, with "Start a board" when sign-up is open.
   */
  const showLanding =
    session === null &&
    server?.board === "closed" &&
    mailedLink === null &&
    openedOnBoard === null && // a notification's link: sign in to read it
    view.kind !== "mentions" &&
    invitation === null &&
    resetSecret === null &&
    approveSecret === null &&
    entry === null;
  if (showLanding && server) {
    return (
      <Landing
        server={server}
        onStart={() => {
          setEntry("register");
          window.scrollTo(0, 0);
        }}
        onSignIn={() => {
          setEntry("signin");
          window.scrollTo(0, 0);
        }}
      />
    );
  }
  /** 3.1: the name the "Back to …" button gives the list of posts. */
  const listName = manyBoards && activeBoard ? activeBoard.name : "all posts";

  /** 3.2.1: on a phone, a signed-in member gets the slim bar instead of the side column. */
  const compact = session !== null && resetSecret === null;
  const statusText =
    loadState === "offline"
      ? "Server not reachable"
      : loadState === "loading"
        ? "Connecting…"
        : closedToMe
          ? "Server online"
          : `Server online, ${accounts.length} ${accounts.length === 1 ? "member" : "members"}`;
  /** "Leave this board": in the side column on a desktop, in the menu on a phone. */
  const leaveControl = (where: "rail" | "menu") =>
    session && manyBoards && activeBoard && !activeBoard.suspended ? (
      <LeaveBoard
        key={`${where}-${activeBoard.board_id}`}
        session={session}
        board={activeBoard}
        onLeft={(remaining) => {
          if (remaining.length > 0) switchTo(remaining[0].board_id, "#/", `You left ${activeBoard.name}.`);
        }}
        onSessionEnded={() => endSession("Your session ended. Sign in again.")}
      />
    ) : null;
  const menuItems: MenuItem[] = session
    ? [
        {
          label: listName === "all posts" ? "All posts" : `Posts on ${listName}`,
          onSelect: () => go({ kind: "all" }),
          current: view.kind === "all",
        },
        {
          label: "Your posts",
          onSelect: () => go({ kind: "user", accountId: session.account_id }),
          current: view.kind === "user" && view.accountId === session.account_id,
        },
        ...(profile?.is_owner && !onSuspendedBoard
          ? [{ label: "Invite people", onSelect: () => go({ kind: "invite" }), current: panel === "invite" }]
          : []),
        ...(boards !== null
          ? [{ label: "New board", onSelect: () => go({ kind: "new-board" }), current: panel === "new-board" }]
          : []),
        ...(profile ? [{ label: "Your account", onSelect: () => go({ kind: "account" }), current: panel === "account" }] : []),
        ...(profile?.is_operator
          ? [{ label: "Operator", onSelect: () => go({ kind: "operator" }), current: panel === "operator" }]
          : []),
        { label: "Sign out", onSelect: () => void signOut() },
      ]
    : [];

  return (
    <>
      {/* 3.2.1: outside the grid below, so that it stays at the top of the whole page while scrolling. */}
      {compact && session && (
        <PhoneBar
          username={session.username}
          emailLine={profile?.email ? `${profile.email}${profile.email_verified ? "" : " (not confirmed)"}` : null}
          loadState={loadState}
          statusText={statusText}
          boards={boards}
          activeBoard={activeBoard}
          onChooseBoard={(boardId) => {
            const next = boards?.find((board) => board.board_id === boardId);
            if (next) switchTo(next.board_id, "#/", `You're on ${next.name}.`);
          }}
          unreadMentions={unreadMentions}
          unreadLabel={unreadLabel}
          onMentions={() => go({ kind: "mentions" })}
          mentionsOpen={view.kind === "mentions"}
          items={menuItems}
          leave={leaveControl("menu")}
          routeKey={`${window.location.hash}|${chosenBoard ?? ""}|${view.kind}`}
        />
      )}
    <div className="shell" data-compact={compact || undefined}>
      <aside className="rail">
        <a
          className="brand"
          href="#/"
          aria-label="Brief!, home"
          onClick={() => {
            if (session === null) setEntry(null); // 3.2: back to the front page
          }}
        >
          <span className="brand-name">Brief!</span>
          <span className="brand-line">Say it in 255.</span>
        </a>
        <p className="brand-about">A small message board. Every post fits in 255 characters, so every post gets read.</p>

        {session && resetSecret === null ? (
          <section className="me" aria-label="Your account">
            <p className="me-label">Signed in as</p>
            <p className="me-name">{session.username}</p>
            {profile?.email && (
              <p className="me-email">
                {profile.email}
                {!profile.email_verified && " (not confirmed)"}
              </p>
            )}
            {/* 3.1: with more than one board, the one on screen is chosen here. */}
            {manyBoards && (
              <div className="me-board">
                {boards && (
                  <>
                    <label className="me-label" htmlFor="board-choice">
                      Board
                    </label>
                    <select
                      id="board-choice"
                      value={activeBoard?.board_id ?? ""}
                      onChange={(event) => {
                        const next = boards.find((board) => board.board_id === Number(event.target.value));
                        if (next) switchTo(next.board_id, "#/", `You're on ${next.name}.`);
                      }}
                    >
                      {boards.map((board) => (
                        <option key={board.board_id} value={board.board_id}>
                          {board.name}
                        </option>
                      ))}
                    </select>
                    {/* 3.2: board 1 too: its owner hands it over by leaving, like any board. */}
                    {leaveControl("rail")}
                  </>
                )}
              </div>
            )}
            <div className="me-actions">
              <button type="button" className="btn btn-quiet" onClick={() => go({ kind: "mentions" })}>
                Mentions
                {unreadMentions > 0 && (
                  <span className="badge">
                    <span aria-hidden="true">{unreadLabel}</span>
                    <span className="visually-hidden">, {unreadLabel} new</span>
                  </span>
                )}
              </button>
              <button type="button" className="btn btn-quiet" onClick={() => go({ kind: "user", accountId: session.account_id })}>
                Your posts
              </button>
              {profile?.is_owner && !onSuspendedBoard && (
                <button type="button" className="btn btn-quiet" onClick={() => go({ kind: "invite" })}>
                  Invite people
                </button>
              )}
              {boards !== null && (
                <button type="button" className="btn btn-quiet" onClick={() => go({ kind: "new-board" })}>
                  New board
                </button>
              )}
              {profile && (
                <button type="button" className="btn btn-quiet" onClick={() => go({ kind: "account" })}>
                  Your account
                </button>
              )}
              {profile?.is_operator && (
                <button type="button" className="btn btn-quiet" onClick={() => go({ kind: "operator" })}>
                  Operator
                </button>
              )}
              <button type="button" className="btn btn-quiet" onClick={() => void signOut()}>
                Sign out
              </button>
            </div>
          </section>
        ) : (
          <AuthPanel
            key={`${invitation?.secret ?? "no-invitation"}-${entry ?? ""}`}
            invitation={invitation}
            initialMode={entry ?? undefined}
            onSignedIn={signedIn}
            takenUsernames={loadState === "ready" && !closedToMe ? takenUsernames : null}
            server={server}
            resetSecret={resetSecret}
            onResetClosed={resetClosed}
          />
        )}

        <p className="status" data-state={loadState}>
          <span className="status-dot" aria-hidden="true" />
          {statusText}
        </p>
        <p className="rail-links">
          <a href="/docs/index.html">API docs</a>
          <a href="/terms.html">Terms</a>
          <a href="/privacy.html">Privacy</a>
          {/* 2.6: what Brief! is, how to use it, pricing, FAQ and refunds, as plain pages like Terms and Privacy. */}
          <a href="/help/index.html">Help</a>
        </p>
        {!session && (
          <p className="rail-also">
            Also from OneTechly:{" "}
            <a href="https://pixelperfectapi.net" target="_blank" rel="noopener noreferrer">
              PixelPerfect
            </a>
            , a screenshot API for developers.
          </p>
        )}
        {/* 3.2.1: one install note at a time: on a phone it closes the page instead. */}
        {!(compact && narrow) && <InstallHint />}
      </aside>

      <main className="main">
        <header className="main-head">
          <h1>{heading}</h1>
          <div className="main-head-actions">
            {view.kind !== "all" && (
              <button type="button" className="btn btn-quiet" onClick={() => go({ kind: "all" })}>
                Back to {listName}
              </button>
            )}
            {!closedToMe && (
              <button
                type="button"
                className="btn btn-quiet"
                onClick={() => {
                  void refresh();
                  void loadMentions();
                  void loadProfile();
                  void loadBoards(); // 3.1: a board joined in another tab, a new member count
                  setInviteTick((tick) => tick + 1);
                  // Not while a card is busy: its answer would land in a card that is gone (review of 2.9.2).
                  if (panelBusy.current.count === 0) setPanelGeneration((generation) => generation + 1);
                  setPageNotice(null); // a notice about an earlier action, as a reload would drop it
                }}
              >
                Refresh
              </button>
            )}
          </div>
        </header>

        {pageNotice && (
          <p className="page-notice" data-tone={pageNotice.tone} role="status">
            <span>{pageNotice.text}</span>
            <button type="button" className="link" onClick={() => setPageNotice(null)}>
              Dismiss
            </button>
          </p>
        )}

        {approveSecret && <ApprovalPanel secret={approveSecret} onClose={() => setApproveSecret(null)} />}

        {/* 3.1: an invitation link opened while signed in: join its board with this account. */}
        {session && invitation && resetSecret === null && (
          <JoinBoardCard
            session={session}
            invitation={invitation}
            onJoined={(board) => switchTo(board.board_id, "#/", `You joined ${board.name}.`)}
            onDismiss={() => setInvitation(null)}
            onSessionEnded={() => endSession("Your session ended. Sign in again.")}
          />
        )}

        {session && panel === "invite" ? (
          <PanelBusy.Provider value={panelBusy.current}>
            <InvitePanel
              key={`invite-${panelGeneration}`}
              session={session}
              refreshKey={inviteTick}
              onSessionEnded={() => endSession("Your session ended. Sign in again.")}
            />
          </PanelBusy.Provider>
        ) : session && panel === "new-board" ? (
          <PanelBusy.Provider value={panelBusy.current}>
            <NewBoardPanel
              key={`new-board-${panelGeneration}`}
              session={session}
              boards={boards}
              onCreated={(board) => switchTo(board.board_id, "#/invite", `${board.name} is ready. Invite people to it.`)}
              onSessionEnded={() => endSession("Your session ended. Sign in again.")}
            />
          </PanelBusy.Provider>
        ) : session && panel === "operator" ? (
          <PanelBusy.Provider value={panelBusy.current}>
            <OperatorPanel
              key={`operator-${panelGeneration}`}
              session={session}
              onSessionEnded={() => endSession("Your session ended. Sign in again.")}
            />
          </PanelBusy.Provider>
        ) : session && panel === "account" ? (
          <PanelBusy.Provider value={panelBusy.current}>
            <AccountPanel
              key={`account-${panelGeneration}`}
              onSignOut={() => void signOut()}
              session={session}
              profile={profile}
              onDeleted={() => {
                go({ kind: "all" });
                endSession("Your account and your posts were deleted.");
              }}
              onSessionEnded={() => endSession("Your session ended. Sign in again.")}
              server={server}
              onTokenRenewed={tokenRenewed}
              onPushChange={notePushState}
              onProfile={setProfile}
              onReload={loadProfile}
              boards={boards}
            />
          </PanelBusy.Provider>
        ) : session && activeBoard?.suspended ? (
          // 3.2: the operator suspended this board. Nothing on it can be read until that is lifted.
          <section className="card suspended-notice" aria-label="Board suspended">
            <h2 className="card-title">{activeBoard.name} is suspended</h2>
            <p>
              The operator of Brief! has suspended this board, so nothing on it can be read or posted for now, and its invitation links
              don't work. Nothing on it has been deleted. To ask why, or to ask for it back, write to{" "}
              <a href="mailto:support@briefmessage.net">support@briefmessage.net</a>.
            </p>
          </section>
        ) : (
          <>
            {session && profile && (
              <EmailStatus
                key={session.account_id}
                session={session}
                profile={profile}
                onProfile={setProfile}
                onSessionEnded={() => endSession("Your session ended. Sign in again.")}
                onReload={loadProfile}
              />
            )}

            {session ? (
              // While the address waits for confirmation, the "Check your email" step above takes the composer's place.
              postingBlocked === null && <Composer username={session.username} onPost={post} blocked={postingBlocked} />
            ) : closedToMe || server === null ? null : (
              <p className="signin-nudge">Reading is open to everyone. Sign in to post.</p>
            )}

            {/*
              2.9: the offer at the right moment. Once the member has been mentioned, on the board
              itself, and once: "Not now" (or turning them on) is remembered in this browser.
              The card shows nothing unless notifications are simply off on this device.
            */}
            {view.kind === "all" && session && server?.push && pushOfferOpen && mentions.length > 0 && (
              <NotificationsCard
                key={`offer-${session.token}`}
                session={session}
                variant="offer"
                onChange={notePushState}
                onSessionEnded={() => endSession("Your session ended. Sign in again.")}
                onAnswered={() => {
                  savePushOfferAnswered(session.account_id);
                  setPushOfferOpen(false);
                }}
              />
            )}

            {/* 2.8: notifications that arrive with Brief! closed, where the server and the browser offer them. */}
            {showingMentions && session && server?.push && (
              <NotificationsCard
                key={session.token}
                session={session}
                variant="prompt"
                onChange={notePushState}
                onSessionEnded={() => endSession("Your session ended. Sign in again.")}
              />
            )}

            {/* Otherwise the alerts of 2.2, which work while Brief! is open in a tab. */}
            {showingMentions && alertPermission !== "unsupported" && (!server?.push || pushHere === "unsupported") && (
              <p className="alerts">
                {alertPermission === "granted" ? (
                  "Desktop alerts are on. You'll be told about new mentions while Brief! is open in a tab."
                ) : alertPermission === "denied" ? (
                  "Desktop alerts are blocked for this site in your browser settings."
                ) : (
                  <>
                    Want to know when you're mentioned while you work in another window?{" "}
                    <button type="button" className="link" onClick={() => void turnOnAlerts()}>
                      Turn on desktop alerts
                    </button>
                  </>
                )}
              </p>
            )}

            {loadState === "offline" ? (
              <div className="notice" role="alert">
                <p className="notice-title">{window.navigator.onLine ? "The server isn't responding." : "You're offline."}</p>
                <p>
                  {!window.navigator.onLine
                    ? "Posts will load again when your connection is back."
                    : onOwnMachine
                      ? "Start the API (it listens on port 8080), then refresh."
                      : "It may be starting up. Try again in a moment."}
                </p>
                <button type="button" className="btn btn-primary" onClick={() => void refresh()}>
                  Try again
                </button>
              </div>
            ) : loadState === "loading" && shown.length === 0 ? (
              <p className="quiet">{session === null && server === null ? "Connecting…" : "Loading posts…"}</p>
            ) : closedToMe ? (
              entry === "register" && server?.signup === "open" && invitation === null ? (
                // 3.2: came from "Start a board" on the front page.
                <div className="notice">
                  <p className="notice-title">Your board, in one step.</p>
                  <p>
                    Name your board and create your account in the form. Then confirm your address from the mail we send, and invite the
                    people you want on it. Only they will be able to read it.
                  </p>
                  <p>
                    <button type="button" className="link" onClick={() => setEntry(null)}>
                      Back to the front page
                    </button>
                  </p>
                </div>
              ) : (
                <div className="notice">
                  <p className="notice-title">This board is for invited members.</p>
                  <p>Sign in to read and post. To join, ask the person who runs this board to invite you.</p>
                  {entry !== null && (
                    <p>
                      <button type="button" className="link" onClick={() => setEntry(null)}>
                        Back to the front page
                      </button>
                    </p>
                  )}
                </div>
              )
            ) : shown.length === 0 ? (
              <div className="notice">
                <p className="notice-title">
                  {showingMentions
                    ? "No one has mentioned you yet."
                    : viewedAccountId === null
                      ? "Nothing here yet."
                      : viewingSelf
                        ? "You haven't posted yet."
                        : `${viewedName} hasn't posted yet.`}
                </p>
                <p>
                  {showingMentions
                    ? `When someone writes "${session?.username}" in a post, it appears here.`
                    : session
                      ? "Write the first post in the box above."
                      : "Sign in and write the first post."}
                </p>
              </div>
            ) : (
              <>
                <ol className="feed" aria-label={heading}>
                  {shown.map((message) => (
                    <MessageItem
                      key={message.message_id}
                      message={message}
                      authorName={names.get(message.posted_by) ?? `user ${message.posted_by}`}
                      accounts={accounts}
                      isOwn={session?.account_id === message.posted_by}
                      isNew={message.message_id === newId}
                      mentionsYou={mentionsMe(message)}
                      onOpenAuthor={(accountId) => go({ kind: "user", accountId })}
                      onSave={save}
                      onDelete={remove}
                    />
                  ))}
                </ol>
                {!showingMentions && feed.hasMore && (
                  <p className="feed-more">
                    <button type="button" className="btn btn-quiet" disabled={loadingOlder} onClick={() => void loadOlder()}>
                      {loadingOlder ? "Loading…" : "Show older posts"}
                    </button>
                  </p>
                )}
                {showingMentions && mentionFeed.hasMore && (
                  <p className="feed-more">
                    <button
                      type="button"
                      className="btn btn-quiet"
                      disabled={loadingOlderMentions}
                      onClick={() => void loadOlderMentions()}
                    >
                      {loadingOlderMentions ? "Loading…" : "Show older mentions"}
                    </button>
                  </p>
                )}
              </>
            )}
          </>
        )}
      </main>

      {/* 3.2.1: on a phone the links and the install note close the page, after the posts. */}
      {compact && (
        <footer className="page-foot">
          <p className="page-foot-links">
            <a href="/help/index.html">Help</a>
            <a href="/terms.html">Terms</a>
            <a href="/privacy.html">Privacy</a>
            <a href="/docs/index.html">API docs</a>
          </p>
          {narrow && <InstallHint />}
          <p className="page-foot-maker">Brief! by OneTechly</p>
        </footer>
      )}

      <div className="toast" role="status" aria-live="polite" data-show={toast !== null}>
        {toast}
      </div>
    </div>
    </>
  );
}
