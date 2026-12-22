# Pictures for notes.casa

Takes the desktop and phone pictures, light and dark, and the share image that
link previews show. It uses made-up notes in a throwaway Chrome profile, signed
out, so no real note or account is touched.

1. Start the web app on port 8102 (`npx expo start --web --port 8102`).
2. Install the library that drives Chrome, once, outside the app:
   ```bash
   npm install --prefix ~/site-pictures-tools puppeteer-core
   ```
3. Take them (about a minute):
   ```bash
   PUPPETEER_FROM=~/site-pictures-tools node scripts/site-pictures/capture.cjs ~/site-pictures
   ```
4. Turn them into the website's files, in the `open-notes-website` repo's
   `open_notes_website/public/images/`:
   `cwebp -q 86 -resize 1920 0` for desktop, `cwebp -q 86` for phone,
   `magick share.png -quality 88 share-….jpg` for the share image. Give them new
   names each time and update the pages, or browsers show the old ones.

The notes are in `notes/`, and `NOTES` in `capture.cjs` sets how old each one
looks. The clock always reads 9:41.
