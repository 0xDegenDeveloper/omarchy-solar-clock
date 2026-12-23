import AppKit
import Combine
import SwiftUI

final class AppSettings: ObservableObject {
    static let shared = AppSettings()

    @Published var showMenuBar: Bool {
        didSet { UserDefaults.standard.set(showMenuBar, forKey: Keys.show) }
    }

    /// Whether the icon's window was actually placed on a menu bar.
    @Published var menuBarOnScreen = true

    static var permissionPromptDismissed: Bool {
        get { UserDefaults.standard.bool(forKey: Keys.dismissed) }
        set { UserDefaults.standard.set(newValue, forKey: Keys.dismissed) }
    }

    private init() {
        let defaults = UserDefaults.standard
        showMenuBar = defaults.object(forKey: Keys.show) == nil ? true : defaults.bool(forKey: Keys.show)
    }

    private enum Keys {
        static let show = "hippie-widgets.showMenuBar"
        static let dismissed = "hippie-widgets.menuBarPromptDismissed"
    }
}

struct SettingsView: View {
    @ObservedObject private var settings = AppSettings.shared

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Toggle("Show in the menu bar", isOn: $settings.showMenuBar)
                .font(.system(size: 13))

            if settings.showMenuBar && !settings.menuBarOnScreen {
                VStack(alignment: .leading, spacing: 8) {
                    Text("macOS is hiding the icon. Turn Hippie Widgets on under Allow in the Menu Bar.")
                        .font(.system(size: 12))
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                    Button("Open Menu Bar Settings", action: openMenuBarSettings)
                }
            }

            Divider()

            VStack(alignment: .leading, spacing: 6) {
                Text("Desktop widget")
                    .font(.system(size: 13, weight: .semibold))
                Text("Right-click the desktop, choose Edit Widgets, and add Sun, Moon, or Moon Phase. Each uses the same place and stays on that picture, whichever view the menu bar is showing. They show a snapshot and do not scrub.")
                    .font(.system(size: 12))
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            Divider()

            Text("The offline city list is from [GeoNames](https://www.geonames.org/), shortened, under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).")
                .font(.system(size: 12))
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(20)
        .frame(width: 420, alignment: .leading)
    }
}

func openMenuBarSettings() {
    guard let url = URL(string: "x-apple.systempreferences:com.apple.ControlCenter-Settings.extension") else { return }
    NSWorkspace.shared.open(url)
}

final class SettingsWindow {
    private var window: NSWindow?

    func show() {
        NSApp.activate(ignoringOtherApps: true)
        if window == nil {
            let host = NSHostingController(rootView: SettingsView())
            let window = NSWindow(contentViewController: host)
            window.title = "Hippie Widgets"
            window.styleMask = [.titled, .closable]
            window.isReleasedWhenClosed = false
            window.setContentSize(host.view.fittingSize)
            window.center()
            self.window = window
        }
        window?.makeKeyAndOrderFront(nil)
    }
}
