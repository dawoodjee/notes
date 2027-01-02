/**
 * Test entry point. `npm test`.
 *
 * Imports each suite for its side effects (the describe/it calls register and
 * run immediately), then reports once. Kept explicit rather than globbing, so
 * a new suite is a deliberate line in a diff.
 */
import './counts.test';
import './grouping.test';
import './note.test';
import './swipeMath.test';
import './pull.test';
import './htmlMigrate.test';
import './paneChrome.test';
import './toolbarContext.test';
import './overlay.test';
import './formatPanel.test';
import './sheetShape.test';
import './swipeIndent.test';
import './writing.test';
import './addresses.test';
import './images.test';
import './midnight.test';
import './about.test';
import './undoHistory.test';
import './undoPersist.test';
import './editorWrite.test';
import './saveQueue.test';
import './mergeBody.test';
import './mergeNote.test';
import './mergeGuard.test';
import './syncSim.test';
import './plainTextBody.test';
import './paragraphStyle.test';
import './editorChrome.test';
import './findMatches.test';
import './wrapPairs.test';
import './reorder.test';
import './syncedSettings.test';
import './gateKey.test';
import './resolveSetting.test';
import './folderPane.test';
import './headTags.test';
import './palette.test';
import './htmlToMarkdown.test';
import './markdownToHtml.test';
import './archiveLayout.test';
import './suspension.test';
import './signups.test';
import './editGate.test';
import './envelope.test';
import './issueLog.test';
import './notesStore.test';
import './search.test';
import './secureStorageWeb.test';
import './emailLink.test';
import './deviceLink.test';
import './coalesceCrud.test';
import './authErrors.test';
import './webRedirect.test';
import './desktopTopBar.test';
import './sheetMount.test';
import './basePath.test';
import './oauthReturn.test';
import './editingRules.test';
import './colourPalette.test';
import './brandedQr.test';
import './noteMargin.test';
import './themeChoice.test';
import './listMetrics.test';
import './listMotion.test';
import './accountName.test';
import './formatUse.test';
import './padTopBar.test';
import './doubleTap.test';
import './sayings.test';
import './paneSlide.test';
import './shortcuts.test';
import './windowStrip.test';
import './listLines.test';
import './pastedStyles.test';
import './failures.test';
import './keepsNotes.test';
import './engineDownload.test';
import './tidy.test';
import './voice.test';
import { report } from './harness';

report();
