import SwiftUI
import UIKit

/// What is on the screen: the lock, the first start, a vault that can't be opened, or the tabs.
struct RootView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.scenePhase) private var phase

    var body: some View {
        GateLock {
            // Not a Group: that would hang the sheets on the page inside, and they would close when the page changes.
            ZStack {
                switch app.stage {
                case .opening:
                    opening
                case .cantOpen(let reason):
                    CantOpenScreen(reason: reason)
                case .ready:
                    // The codes never wait for the account.
                    if !isFirstStart {
                        MainTabs()
                    } else if app.account.isKnown {
                        GateFirstStart { app.firstStartIsDone() }.onAppear { app.welcomeWasShown = true }
                    } else {
                        opening
                    }
                }
            }
            .modifier(Presentations())
        }
        .onChange(of: phase, initial: true) { _, phase in
            // Face ID and the other questions of the system also make the app inactive. The locked screen shows nothing anyway, and a cover
            // that comes and goes around a question flickers.
            PrivacyCover.set(phase == .background || phase == .inactive && !app.account.isLocked && !app.account.isAsking)
            switch phase {
            case .active: app.cameToFront()
            case .inactive:
                app.isInFront = false
                app.runner.leaving()
            case .background: app.wentToBack()
            default: break
            }
        }
        // The question is over and the app is still not in front: somebody looks at the app switcher.
        .onChange(of: app.account.isAsking) { _, asks in
            if !asks, phase == .inactive, !app.account.isLocked { PrivacyCover.set(true) }
        }
        .onChange(of: app.account.isLocked) { _, locked in if !locked { app.unlocked() } }
        .onChange(of: app.account.person) { _, _ in Task { await app.personChanged() } }
        .onChange(of: app.stage == .ready && app.account.isKnown, initial: true) { _, known in if known { app.becameKnown() } }
        .onOpenURL { app.openLink($0) }
        .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
            if let url = activity.webpageURL { app.openLink(url) }
        }
    }

    /// Also while somebody is signed in already: after creating an account the shared screens still show the 12 words.
    private var isFirstStart: Bool { app.isFirstStart }

    private var opening: some View {
        ZStack {
            t.bg.ignoresSafeArea()
            AppMark(size: 72)
        }
        .accessibilityElement(children: .ignore).accessibilityLabel(Text("Opening your codes")).accessibilityIdentifier("opening")
    }
}

/// The sheets, the full screens, the picture picker and the message, once for the whole app.
private struct Presentations: ViewModifier {
    @Environment(AppModel.self) private var app

    func body(content: Content) -> some View {
        @Bindable var app = app
        content
            .messages()
            .sheet(item: $app.sheet, onDismiss: { app.closed() }) { sheet in
                Themed { SheetContent(sheet: sheet) }.messages().onAppear { app.isCovered = true }
            }
            .fullScreenCover(item: $app.cover, onDismiss: { app.closed() }) { cover in
                Themed { CoverContent(cover: cover) }.messages().onAppear { app.isCovered = true }
            }
            .modifier(PictureFlow(isPresented: $app.choosesPicture))
            .onChange(of: app.choosesPicture) { _, on in
                if on { app.isCovered = true; return }
                // The picker doesn't say when it is gone, and what opens while it still slides away can get lost.
                Task {
                    try? await Task.sleep(for: .milliseconds(600))
                    self.app.closed()
                }
            }
    }
}

private struct SheetContent: View {
    @Environment(\.theme) private var t
    let sheet: AppSheet
    var body: some View {
        Group {
            switch sheet {
            case .check(let new): CheckCodeScreen(new: new)
            case .enterKey: EnterKeyScreen()
            case .importing(let start): ImportFlow(start: start)
            case .makeBackup: MakeBackupScreen()
            case .secondCopy: SecondCopyScreen()
            case .edit(let id): EditCodeScreen(id: id)
            case .moveToGroup(let ids): MoveToGroupScreen(ids: ids)
            case .addToGroup(let id): AddToGroupScreen(groupId: id)
            case .setupKey(let id): SetupKeyScreen(id: id)
            case .newMasterKey: NewMasterKeyScreen()
            }
        }
        .bbSheet(t)
    }
}

private struct CoverContent: View {
    @Environment(AppModel.self) private var app
    let cover: AppCover
    var body: some View {
        @Bindable var app = app
        ZStack {
            switch cover {
            case .scan(let purpose): ScanScreen(purpose: purpose)
            case .emptiedElsewhere: EmptiedElsewhereScreen()
            case .leaving: SignOutQuestionScreen()
            case .signIn: GateFirstStart(start: .signIn, onClose: { app.closeAccount() }, onDone: { app.signInIsDone() })
            case .account(let page): GateAccountPage(start: page) { app.closeAccount() }
            }
        }
        .sheet(item: $app.overAccount) { sheet in
            Themed { SheetContent(sheet: sheet) }.messages()
        }
    }
}

extension View {
    /// The message at the bottom. The tabs keep room for the bar themselves (`bottom`).
    func messages(bottom: CGFloat = Space.lg) -> some View { modifier(Messages(bottom: bottom)) }
    /// The clock runs while this is on screen.
    func watchesCodes() -> some View { modifier(WatchesCodes()) }
}

private struct Messages: ViewModifier {
    @Environment(AppModel.self) private var app
    @Environment(\.accessibilityReduceMotion) private var still
    @State private var keyboardTop: CGFloat = .infinity
    let bottom: CGFloat

    func body(content: Content) -> some View {
        content
            .overlay {
                GeometryReader { area in
                    ZStack(alignment: .bottom) {
                        // Under a sheet or a full screen the message is drawn there, not twice.
                        if let message = app.message {
                            Themed {
                                MessagePill(text: message.text, failed: message.failed, action: message.action, onAction: message.run)
                            }
                            .padding(.bottom, room(above: area.frame(in: .global).maxY))
                            .transition(still ? .opacity : .move(edge: .bottom).combined(with: .opacity))
                            .id(message.id)
                        }
                    }
                    // Around the part that comes and goes: it slides over its own height, not over the whole screen.
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                }
                // The keyboard is counted here, once, whatever the screen under it does with it.
                .ignoresSafeArea(.keyboard)
            }
            .animation(.snappy, value: app.message?.id)
            .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillChangeFrameNotification)) { note in
                guard let frame = note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect else { return }
                // With "Prefer Cross-Fade Transitions" a keyboard that goes says 0, not the bottom of the screen.
                keyboardTop = frame.minY > 0 ? frame.minY : .infinity
            }
    }

    private func room(above end: CGFloat) -> CGFloat {
        let overTabs = app.sheet == nil && app.cover == nil && app.showsTabs
        let covered = end - keyboardTop
        // While searching the field stands on the keyboard.
        if covered > 0 { return covered + (overTabs && app.tab == .search ? 60 : Space.sm) }
        return bottom + (overTabs ? 56 : 0)
    }
}

private struct WatchesCodes: ViewModifier {
    @Environment(CodeClock.self) private var clock
    func body(content: Content) -> some View {
        content.onAppear { clock.watch() }.onDisappear { clock.unwatch() }
    }
}

extension AppModel {
    /// Whether the tab bar is at the bottom of the screen now.
    var showsTabs: Bool { stage == .ready && !isFirstStart }
    var isFirstStart: Bool { !settings.firstStartDone && !skipsWelcome && snapshot.items.isEmpty && snapshot.trash.isEmpty }
}
