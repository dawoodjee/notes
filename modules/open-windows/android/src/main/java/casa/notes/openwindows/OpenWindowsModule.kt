package casa.notes.openwindows

import android.os.Build
import android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
import android.view.inspector.WindowInspector
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

/**
 * Each Android window says for itself whether the clock and battery over it are
 * dark or light. React Native only tells the main window. A sheet or a dialog
 * is a window of its own and copies the setting once, when it opens, so a
 * change of theme inside Settings left white on white.
 */
class OpenWindowsModule : Module() {
  override fun definition() = ModuleDefinition {
    Name("OpenWindows")

    // Android 10 and older can't list their windows or be told this way; there
    // the colours catch up when the sheet is next opened.
    AsyncFunction("setDarkIcons") { dark: Boolean ->
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val bars = APPEARANCE_LIGHT_STATUS_BARS or APPEARANCE_LIGHT_NAVIGATION_BARS
        WindowInspector.getGlobalWindowViews().forEach {
          it.windowInsetsController?.setSystemBarsAppearance(if (dark) bars else 0, bars)
        }
      }
    }.runOnQueue(Queues.MAIN)
  }
}
