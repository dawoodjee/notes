package com.swmansion.enriched.common

// Editor's own HTML is wrapped in <html>...</html> and surrounding whitespace is ignored.
fun isInternalHtml(text: CharSequence): Boolean {
  val trimmed = text.trim()
  return trimmed.startsWith("<html>") && trimmed.endsWith("</html>")
}

// Vendored (patch 0022): for a paste. A whole document from another app (a
// saved web page, Apple's "Cocoa HTML Writer") can also be wrapped in <html>,
// but it isn't the editor's own format; that never has a head, body or doctype.
fun isInternalPastedHtml(text: CharSequence): Boolean {
  if (!isInternalHtml(text)) return false
  return listOf("<head", "<body", "<!doctype", "<meta").none { text.contains(it, ignoreCase = true) }
}
