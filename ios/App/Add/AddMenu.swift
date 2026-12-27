import SwiftUI

/// What is in the menu under the +. Goes inside `Menu { AddMenu() } label: { … }`.
struct AddMenu: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        Section {
            Button { app.open(.scan(.add)) } label: { Label("Scan a QR code", systemImage: "qrcode") }
                .accessibilityIdentifier("add-scan")
            Button { app.openPictures() } label: { Label("From a picture", systemImage: "photo") }
                .accessibilityIdentifier("add-picture")
            Button { app.open(.enterKey) } label: { Label("Enter a setup key", systemImage: "key") }
                .accessibilityIdentifier("add-key")
        }
        Section {
            Button { app.open(.importing(.choose)) } label: { Label("Import from another app", systemImage: "square.and.arrow.down") }
                .accessibilityIdentifier("add-import")
            Button { app.open(.importing(.restore)) } label: { Label("Restore a backup file", systemImage: "clock.arrow.circlepath") }
                .accessibilityIdentifier("add-restore")
        }
    }
}
