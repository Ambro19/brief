/**
 * Which browser this is, where Brief! has to behave differently (2.9.1).
 *
 * Samsung Internet, the default browser on Samsung phones, installs web apps through an Android
 * package it has built for each site. Those packages target an old Android version, so on Android
 * 14 and later Google Play Protect blocks them as "Unsafe app ... built for an older version of
 * Android". Chrome's are built by Google and install cleanly. So Brief! is not offered for install
 * in Samsung Internet (see index.html) and the sidebar suggests Chrome there.
 */

/** True in Samsung Internet. Its user agent names it ("SamsungBrowser/27.0"); index.html uses the same test. */
export function isSamsungInternet(): boolean {
  return /SamsungBrowser/i.test(window.navigator.userAgent);
}

/** True in Samsung Internet on Android, where "open it in Chrome" can work (not its Windows edition). */
export function isSamsungInternetOnAndroid(): boolean {
  return isSamsungInternet() && /Android/i.test(window.navigator.userAgent);
}

/**
 * A link that opens this page in Chrome on Android. If Chrome is not installed, Android follows the
 * fallback address instead: Chrome's page in the Play Store. The page's #/... view is left out: the
 * intent format uses "#" for itself, and Chrome opens on the board, which is where installing starts.
 */
export function openInChromeLink(): string {
  const { host, pathname, search } = window.location;
  const fallback = encodeURIComponent("https://play.google.com/store/apps/details?id=com.android.chrome");
  return `intent://${host}${pathname}${search}#Intent;scheme=https;package=com.android.chrome;S.browser_fallback_url=${fallback};end`;
}
