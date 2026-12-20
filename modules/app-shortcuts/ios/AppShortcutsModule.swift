import ExpoModulesCore
import UIKit

struct ShortcutRecord: Record {
  @Field var id: String = ""
  @Field var title: String = ""
  @Field var key: String = ""
  @Field var shift: Bool = false
  @Field var alt: Bool = false
  @Field var ctrl: Bool = false
}

private let pressed = Notification.Name("AppShortcutPressed")

extension UIViewController {
  @objc func appShortcutPressed(_ command: UIKeyCommand) {
    // A sheet is in front: the shortcut isn't for the notes behind it.
    if presentedViewController != nil { return }
    NotificationCenter.default.post(name: pressed, object: command.propertyList)
  }
}

/// iOS asks the focused view, then everything that contains it, which keyboard
/// shortcuts they have. Giving them to the app's outermost screen covers both
/// the editor and the app with nothing focused.
public class AppShortcutsModule: Module {
  private var installed: [UIKeyCommand] = []
  private weak var owner: UIViewController?
  private var observer: NSObjectProtocol?

  public func definition() -> ModuleDefinition {
    Name("AppShortcuts")
    Events("onShortcut")

    OnCreate {
      self.observer = NotificationCenter.default.addObserver(
        forName: pressed, object: nil, queue: .main
      ) { [weak self] note in
        guard let id = note.object as? String else { return }
        self?.sendEvent("onShortcut", ["id": id])
      }
    }
    OnDestroy {
      if let observer = self.observer { NotificationCenter.default.removeObserver(observer) }
    }

    AsyncFunction("setShortcuts") { (shortcuts: [ShortcutRecord]) in
      self.installed.forEach { self.owner?.removeKeyCommand($0) }
      let root = UIApplication.shared.connectedScenes
        .compactMap { $0 as? UIWindowScene }
        .flatMap { $0.windows }
        .first { $0.isKeyWindow }?.rootViewController
      self.owner = root
      self.installed = shortcuts.map(self.command)
      self.installed.forEach { root?.addKeyCommand($0) }
    }.runOnQueue(.main)
  }

  private func command(_ shortcut: ShortcutRecord) -> UIKeyCommand {
    var flags: UIKeyModifierFlags = .command
    if shortcut.shift { flags.insert(.shift) }
    if shortcut.alt { flags.insert(.alternate) }
    if shortcut.ctrl { flags.insert(.control) }
    let command = UIKeyCommand(
      title: shortcut.title,
      action: #selector(UIViewController.appShortcutPressed(_:)),
      input: shortcut.key,
      modifierFlags: flags,
      propertyList: shortcut.id
    )
    command.discoverabilityTitle = shortcut.title
    command.wantsPriorityOverSystemBehavior = true
    return command
  }
}
