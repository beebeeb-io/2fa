import AuthenticationServices
import Foundation

/// The site or app that asks for a code, and which codes are likely meant for it.
struct AskingSite {
    /// Lower case, without a scheme, port or path. Nil for an app no site vouches for.
    let host: String?
    private let appName: String?

    /// Anybody can have a page under these, so the name in front says nothing about whose page it is.
    private static let hosting = ["github.io", "gitlab.io", "pages.dev", "workers.dev", "web.app", "firebaseapp.com", "vercel.app",
                                  "netlify.app", "herokuapp.com", "myshopify.com", "blogspot.com", "wordpress.com",
                                  "azurewebsites.net", "amazonaws.com", "cloudfront.net"]

    init(_ identifiers: [ASCredentialServiceIdentifier]) {
        host = identifiers.lazy.compactMap(Self.host(of:)).first
        appName = identifiers.first { $0.type == .app }?.displayName
    }

    /// Codes filled on this very site before, then those of a site above or below it, then those with a matching name. Each
    /// part keeps the order of the list.
    func suggested(from items: [OtpItem]) -> [OtpItem] {
        let ranked = items.map { (item: $0, rank: rank($0)) }
        return (0...2).flatMap { rank in ranked.filter { $0.rank == rank }.map(\.item) }
    }

    private func rank(_ item: OtpItem) -> Int? {
        if let host {
            if item.sites.contains(host) { return 0 }
            guard !Self.hosting.contains(where: { host.hasSuffix("." + $0) }) else { return nil }
            if item.sites.contains(where: { host.hasSuffix("." + $0) || $0.hasSuffix("." + host) }) { return 1 }
        }
        let service = Self.letters(item.service)
        guard service.count >= 3 else { return nil }
        // Whole words only: "paypal-secure" is not "PayPal".
        let words = item.service.split { !$0.isLetter && !$0.isNumber }.map { Self.letters(String($0)) }
        return names.contains { $0 == service || words.contains($0) } ? 2 : nil
    }

    /// "northwind" for crm.northwind.studio and for login.northwind.co.uk, or the name of the app.
    private var names: [String] {
        guard let host else { return [appName].compactMap { $0.map(Self.letters) }.filter { $0.count >= 3 } }
        var labels = host.split(separator: ".").map(String.init)
        guard labels.count >= 2, !labels.allSatisfy({ $0.allSatisfy(\.isNumber) }) else { return [] }
        let top = labels.removeLast()
        if top.count == 2, labels.count >= 2, let last = labels.last, ["co", "com", "org", "net", "ac", "gov", "edu"].contains(last) {
            labels.removeLast()
        }
        return labels.last.map { [Self.letters($0)] }?.filter { $0.count >= 3 } ?? []
    }

    private static func letters(_ text: String) -> String {
        text.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil).lowercased().filter { $0.isLetter || $0.isNumber }
    }

    private static func host(of identifier: ASCredentialServiceIdentifier) -> String? {
        guard identifier.type == .URL || identifier.type == .domain else { return nil }
        let text = identifier.identifier.trimmingCharacters(in: .whitespaces)
        guard var host = URLComponents(string: text.contains("://") ? text : "https://" + text)?.host?.lowercased() else { return nil }
        while host.hasSuffix(".") { host.removeLast() }
        return host.isEmpty ? nil : host
    }
}
