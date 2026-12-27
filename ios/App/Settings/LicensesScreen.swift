import SwiftUI

/// Our own license, and the work of others this app is made with.
struct LicensesScreen: View {
    @Environment(\.theme) private var t

    private struct Part: Identifiable {
        let name: String
        let license: String
        var id: String { name }
    }

    private let parts: [Part] = [
        Part(name: "RustCrypto (AES-GCM, Argon2, ChaCha20-Poly1305, HMAC, PBKDF2, scrypt, SHA-1, SHA-2)", license: "MIT or Apache-2.0"),
        Part(name: "base64", license: "MIT or Apache-2.0"),
        Part(name: "bip39", license: "CC0-1.0"),
        Part(name: "curve25519-dalek and x25519-dalek", license: "BSD-3-Clause"),
        Part(name: "hyper", license: "MIT"),
        Part(name: "ICU4X", license: "Unicode-3.0"),
        Part(name: "opaque-ke", license: "MIT or Apache-2.0"),
        Part(name: "rand", license: "MIT or Apache-2.0"),
        Part(name: "reqwest", license: "MIT or Apache-2.0"),
        Part(name: "rusqlite", license: "MIT"),
        Part(name: "serde", license: "MIT or Apache-2.0"),
        Part(name: "SQLite", license: "Public domain"),
        Part(name: "subtle", license: "BSD-3-Clause"),
        Part(name: "thiserror", license: "MIT or Apache-2.0"),
        Part(name: "Tokio", license: "MIT"),
        Part(name: "unicode-normalization", license: "MIT or Apache-2.0, and Unicode-3.0"),
        Part(name: "UniFFI", license: "MPL-2.0"),
        Part(name: "uuid", license: "MIT or Apache-2.0"),
        Part(name: "voprf", license: "MIT"),
        Part(name: "zeroize", license: "MIT or Apache-2.0"),
    ]

    var body: some View {
        List {
            Section {
                WebRow(title: "GNU Affero General Public License 3", address: "https://github.com/beebeeb-io/2fa/blob/main/LICENSE", id: "licenses-own")
            } header: {
                Text(verbatim: "Beebeeb 2FA").listText()
            }
            Section {
                ForEach(parts) { part in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: part.name).font(.body).foregroundStyle(t.text)
                        Text(verbatim: part.license).font(.subheadline).foregroundStyle(t.textSecondary)
                    }
                    .padding(.vertical, 2)
                    .accessibilityElement(children: .combine)
                    .accessibilityIdentifier("licenses-part")
                }
            } header: {
                Text("Made with").listText()
            } footer: {
                Text("The source code of core names every part it is built from.").listText()
            }
        }
        .bbList(t)
        .navigationTitle("Licenses")
        .navigationBarTitleDisplayMode(.inline)
    }
}
