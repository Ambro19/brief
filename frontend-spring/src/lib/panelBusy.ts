import { createContext, useContext, useEffect } from "react";

/**
 * 2.9.2: lets Refresh know whether a card in the open panel is in the middle of something (changing
 * the password, sending an invitation, turning notifications on...). Refresh starts the panel afresh,
 * which would throw away that action's answer ("That password isn't right" would never show), so while
 * anything is busy Refresh only reads the lists again and leaves the panel as it is (independent review
 * of 2.9.2). Outside a panel (the board) nobody listens and reporting does nothing.
 */
export interface BusyCounter {
  count: number;
}

export const PanelBusy = createContext<BusyCounter | null>(null);

/** Counts this card as busy while `busy` is true (and stops counting it when it goes away). */
export function useReportBusy(busy: boolean): void {
  const counter = useContext(PanelBusy);
  useEffect(() => {
    if (!busy || counter === null) return;
    counter.count += 1;
    return () => {
      counter.count -= 1;
    };
  }, [busy, counter]);
}
