import AppKit

@main
final class AppDelegate: NSObject, NSApplicationDelegate {
    private var status: StatusController?
    private static var keepAlive: AppDelegate?

    // @main would otherwise call NSApplicationMain, which only creates this
    // delegate from a nib. There is no nib, so the status item was never made.
    static func main() {
        let app = NSApplication.shared
        let delegate = AppDelegate()
        keepAlive = delegate
        app.delegate = delegate
        app.run()
    }

    func applicationDidFinishLaunching(_ notification: Notification) {
        // Create the status item while this is still a normal app. Setting the
        // accessory policy first leaves the menu bar slot with a zero height.
        status = StatusController()
        DispatchQueue.main.async {
            NSApp.setActivationPolicy(.accessory)
        }
    }
}
