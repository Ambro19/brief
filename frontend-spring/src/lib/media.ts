import { useEffect, useState } from "react";

/**
 * 3.2.1: true while the window matches a media query, and kept up to date when it changes
 * (a tablet turned on its side, a window resized). Used where the phone layout and the desktop
 * layout need different components, not just different styles.
 */
export function useMediaQuery(query: string): boolean {
  const [matches, setMatches] = useState(() => window.matchMedia(query).matches);
  useEffect(() => {
    const list = window.matchMedia(query);
    const onChange = () => setMatches(list.matches);
    onChange();
    list.addEventListener("change", onChange);
    return () => list.removeEventListener("change", onChange);
  }, [query]);
  return matches;
}
