package com.swmansion.enriched.common

object GumboNormalizer {
  external fun normalizeHtml(html: String): String?

  // Vendored (patch 0022): for a paste; other apps' fonts, sizes and colours go.
  external fun normalizePastedHtml(html: String): String?
}
