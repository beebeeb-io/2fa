import Foundation

/// How the widget and the app agree on showing one code. The widget opens `link(for:)`, the app asks who is there and then
/// writes down which code may be seen and until when. The code itself is never written: the widget asks core for it.
enum WidgetReveal {
    static let kind = "io.beebeeb.twofa.code"
    static let seconds: TimeInterval = 30
    private static let scheme = "beebeeb-2fa-widget"
    private static let idKey = "widget-shown-id", untilKey = "widget-shown-until"

    static func link(for id: String) -> URL {
        var parts = URLComponents()
        parts.scheme = scheme
        parts.host = "show"
        parts.queryItems = [URLQueryItem(name: "id", value: id)]
        return parts.url!
    }

    /// The id in a link of ours, nil for every other link.
    static func id(in url: URL) -> String? {
        guard url.scheme == scheme, url.host() == "show" else { return nil }
        return URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "id" }?.value
    }

    static func show(_ id: String, until: Date) {
        AppPlace.defaults.set(id, forKey: idKey)
        AppPlace.defaults.set(until, forKey: untilKey)
    }

    static func hide() {
        AppPlace.defaults.removeObject(forKey: idKey)
        AppPlace.defaults.removeObject(forKey: untilKey)
    }

    /// The code that may be seen now, and until when. Never further away than `seconds`, also when the clock of the phone was
    /// moved back.
    static func shown(at now: Date = Date()) -> (id: String, until: Date)? {
        guard let id = AppPlace.defaults.string(forKey: idKey),
              let until = AppPlace.defaults.object(forKey: untilKey) as? Date,
              until > now, until <= now.addingTimeInterval(seconds) else { return nil }
        return (id, until)
    }
}
