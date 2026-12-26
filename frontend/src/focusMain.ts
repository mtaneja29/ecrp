/**
 * Moves the keyboard to the page's content. Needed when the button it was on disappears: otherwise the
 * keyboard, and with it a screen reader, would start again at the top.
 */
export function focusMain() {
  document.getElementById('main')?.focus({ preventScroll: true })
}
