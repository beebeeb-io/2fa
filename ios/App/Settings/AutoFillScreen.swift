import AuthenticationServices
import SwiftUI

/// Turning AutoFill on, and what it does after that.
struct AutoFillScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t
    @Environment(\.scenePhase) private var phase
    /// Nil until iOS answered.
    @State private var isOn: Bool?
    @State private var asking = false
    /// iOS was asked and AutoFill stayed off.
    @State private var refused = false

    var body: some View {
        List {
            about("Fill codes in other apps", "The first time on a site, open AutoFill above the keyboard and pick the code from the list. After that your iPhone offers it there by itself. It asks for Face ID first when App lock is on.")
            state
            about("Setup links and the Camera", "To add codes here from a link or the Camera app: Settings, General, AutoFill & Passwords, Set Up Codes In, 2FA.")
        }
        .bbList(t)
        .navigationTitle("AutoFill").navigationBarTitleDisplayMode(.inline)
        .task { await check() }
        .onChange(of: phase) { _, phase in if phase == .active { Task { await check() } } }
    }

    /// On, the button of iOS, or the way through Settings.
    @ViewBuilder private var state: some View {
        if isOn == true {
            Section {
                Label { Text("On").foregroundStyle(t.greenText) } icon: { Image(systemName: "checkmark").foregroundStyle(t.greenText) }
                    .font(.body.weight(.medium))
                    .listRowBackground(t.greenTint)
                    .accessibilityElement(children: .combine)
                    .accessibilityIdentifier("autofill-on")
            }
        } else if isOn == false, refused {
            Section {
                step(1, "Open Settings, General, AutoFill & Passwords.")
                step(2, "Under AutoFill From, turn on 2FA.")
            }
            Section {
                MainButton("Open Settings", id: "autofill-open-settings") {
                    Task { try? await ASSettingsHelper.openCredentialProviderAppSettings() }
                }
                .listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
            }
        } else if isOn == false {
            Section {
                MainButton("Turn on", busy: asking, id: "autofill-turn-on") { Task { await turnOn() } }
                    .listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
            }
        }
    }

    /// A heading and a text on the ground of the page.
    private func about(_ title: LocalizedStringResource, _ text: LocalizedStringResource) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 6) {
                Text(title).font(.title2.weight(.bold)).foregroundStyle(t.text).accessibilityAddTraits(.isHeader)
                Text(text).font(.body).foregroundStyle(t.textSecondary)
            }
            .listRowInsets(EdgeInsets(top: 0, leading: Space.xs, bottom: 0, trailing: Space.xs))
            .listRowBackground(Color.clear).listRowSeparator(.hidden)
        }
    }

    private func step(_ number: Int, _ text: LocalizedStringResource) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: Space.md) {
            Text(number, format: .number).font(.body.weight(.semibold)).foregroundStyle(t.textSecondary)
            Text(text).font(.body).foregroundStyle(t.text).frame(maxWidth: .infinity, alignment: .leading)
        }
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("autofill-step-\(number)")
    }

    private func check() async {
        let before = isOn
        let now = await ASCredentialIdentityStore.shared.state().isEnabled
        isOn = now
        if now, before == false { await CodeIdentities.write(app.snapshot.items) }
    }

    /// The question of iOS. It is not shown again within 10 seconds, so after a no the page shows the way through Settings.
    private func turnOn() async {
        asking = true
        defer { asking = false }
        refused = !(await ASSettingsHelper.requestToTurnOnCredentialProviderExtension())
        await check()
    }
}
