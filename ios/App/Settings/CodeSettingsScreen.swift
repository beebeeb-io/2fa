import SwiftUI

/// How codes are shown and copied.
struct CodeSettingsScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(\.theme) private var t

    var body: some View {
        @Bindable var settings = app.settings
        List {
            Section {
                toggle("Hide codes until tapped", isOn: $settings.hideCodes, id: "codes-hide")
                toggle("Show the next code", isOn: $settings.showNext, id: "codes-show-next")
                toggle("Copy the next code in the last seconds", isOn: $settings.copyNext, id: "codes-copy-next")
            }
            Section {
                order("Own order", .own, id: "codes-order-own")
                order("By name", .name, id: "codes-order-name")
            } header: { Text("Order").listText() }
            Section {
                CardRow("Empty the clipboard", value: String(localized: "after \(Copy.seconds) seconds")).accessibilityIdentifier("codes-clipboard")
            }
        }
        .bbList(t)
        .navigationTitle("Codes")
        .navigationBarTitleDisplayMode(.inline)
        .onChange(of: settings.hideCodes) { _, _ in app.shownUntil = [:] }
    }

    private func toggle(_ title: LocalizedStringResource, isOn: Binding<Bool>, id: String) -> some View {
        Toggle(isOn: isOn) { Text(title).font(.body).foregroundStyle(t.text) }
            .toggleStyle(.yellow)
            .accessibilityIdentifier(id)
    }

    private func order(_ title: LocalizedStringResource, _ order: PhoneSettings.Order, id: String) -> some View {
        let chosen = app.settings.order == order
        return Button { app.settings.order = order } label: {
            HStack(spacing: Space.md) {
                CardRow(title)
                if chosen { Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(t.text).accessibilityHidden(true) }
            }
        }
        .accessibilityAddTraits(chosen ? .isSelected : [])
        .accessibilityIdentifier(id)
    }
}
