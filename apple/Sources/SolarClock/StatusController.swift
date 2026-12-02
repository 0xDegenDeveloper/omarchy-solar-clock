import AppKit
import Combine
import SwiftUI

final class StatusController: NSObject, NSPopoverDelegate {
    private let item = NSStatusBar.system.statusItem(withLength: NSStatusItem.squareLength)
    private let popover = NSPopover()
    private let menu = NSMenu()
    private let model: ClockModel
    private var sink: AnyCancellable?
    private var symbolShown = ""

    override init() {
        model = ClockModel()
        super.init()

        // macOS remembers a dragged menu bar position only for a named item.
        item.autosaveName = "SolarClock"

        let host = NSHostingController(rootView: PopoverView(model: model))
        host.sizingOptions = [.preferredContentSize]
        host.view.wantsLayer = true
        host.view.layer?.backgroundColor = NSColor.clear.cgColor
        popover.contentViewController = host
        popover.behavior = .transient
        popover.animates = true
        popover.delegate = self

        menu.addItem(NSMenuItem(title: "Refresh Location", action: #selector(refresh), keyEquivalent: ""))
        menu.addItem(.separator())
        menu.addItem(NSMenuItem(title: "Quit Solar Clock", action: #selector(quit), keyEquivalent: "q"))
        for item in menu.items {
            item.target = self
        }

        if let button = item.button {
            button.target = self
            button.action = #selector(click)
            button.sendAction(on: [.leftMouseUp, .rightMouseUp])
        }
        applyStatus()
        sink = model.objectWillChange.sink { [weak self] _ in
            DispatchQueue.main.async { self?.applyStatus() }
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.8) { [weak self] in
            self?.offerMenuBarPermissionIfNeeded()
        }
    }

    @objc private func click() {
        guard let event = NSApp.currentEvent, let button = item.button else { return }
        if event.type == .rightMouseUp {
            popover.performClose(nil)
            NSMenu.popUpContextMenu(menu, with: event, for: button)
            return
        }
        if popover.isShown {
            popover.performClose(nil)
        } else {
            NSApp.activate(ignoringOtherApps: true)
            popover.show(relativeTo: button.bounds, of: button, preferredEdge: .minY)
        }
    }

    @objc private func refresh() { model.refreshLocation() }

    @objc private func quit() { NSApp.terminate(nil) }

    func popoverDidClose(_ notification: Notification) {
        model.closeTransient()
    }

    private func applyStatus() {
        guard let button = item.button else { return }
        button.toolTip = model.tooltip.isEmpty ? "Solar Clock" : model.tooltip
        guard symbolShown != model.symbolName else { return }
        symbolShown = model.symbolName
        // Monochrome keeps every symbol layer one weight. A hierarchical
        // symbol would draw its secondary layer as a pale ring around the sun.
        let config = NSImage.SymbolConfiguration(pointSize: 15, weight: .medium)
            .applying(.preferringMonochrome())
        button.symbolConfiguration = config
        let image = NSImage(systemSymbolName: model.symbolName, accessibilityDescription: "Solar Clock")
        image?.isTemplate = true
        button.image = image
        button.imagePosition = image == nil ? .noImage : .imageOnly
        if image == nil { button.title = "☀" }
        item.isVisible = true
    }

    /// macOS 26 and later hide a new menu bar icon until the app is allowed
    /// under System Settings → Menu Bar. The status item still exists; its
    /// window is just never placed on the bar.
    private func offerMenuBarPermissionIfNeeded() {
        guard let button = item.button else { return }
        let height = button.window?.frame.height ?? 0
        if button.window?.screen != nil, height > 1 { return }
        NSApp.activate(ignoringOtherApps: true)
        let alert = NSAlert()
        alert.messageText = "Allow Solar Clock in the menu bar"
        alert.informativeText = "macOS hides a new menu bar icon until you allow it. Open Menu Bar settings and turn Solar Clock on, under Allow in the Menu Bar."
        alert.addButton(withTitle: "Open Menu Bar Settings")
        alert.addButton(withTitle: "Not Now")
        if alert.runModal() == .alertFirstButtonReturn,
           let url = URL(string: "x-apple.systempreferences:com.apple.ControlCenter-Settings.extension") {
            NSWorkspace.shared.open(url)
        }
    }
}
