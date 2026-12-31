# Expo HAS CHANGED

Read the exact versioned docs at https://docs.expo.dev/versions/v54.0.0/ before writing any code.

## Focused code lookup

When a SpannerCG index is available, start symbol searches with `scripts/cg SYMBOL`.
It filters workspace hits to tracked files in this checkout. Read only the relevant
line ranges. For call paths, use `spannercg explore --max-files 2 "Class method"`
and keep only relevant results. Avoid rereading source already returned.
Use `rg` for missing or stale hits, untracked files and the vendored editor.

## Internationalization

Use localization resources for new UI copy, locale-aware formatting and plurals,
and layout that supports RTL and longer translations. Preserve Unicode text and
selection boundaries. Keep speech language independent of interface language.
