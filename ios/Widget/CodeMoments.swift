import Foundation
import WidgetKit

/// The widget from one moment on.
struct Moment: TimelineEntry {
    enum Content {
        case codes([Slot])
        case nothing
        /// The vault can't be read now.
        case trouble
    }

    struct Slot: Identifiable {
        let id: String
        let service: String
        let letter: String
        let tone: UInt8
        /// Only for the code the person just asked for.
        var shown: Shown?
    }

    struct Shown {
        let digits: String
        let from: Date
        let until: Date
    }

    let date: Date
    let content: Content
}

struct CodeMoments: AppIntentTimelineProvider {
    func placeholder(in context: Context) -> Moment { Self.example(context.family) }

    func snapshot(for configuration: ChooseCodes, in context: Context) async -> Moment {
        if context.isPreview { return Self.example(context.family) }
        return await Self.moments(configuration, context.family).first ?? Self.example(context.family)
    }

    /// Everything at once: the code, the one after it, and hidden again. iOS then needs nothing from us to hide it.
    func timeline(for configuration: ChooseCodes, in context: Context) async -> Timeline<Moment> {
        let moments = await Self.moments(configuration, context.family)
        if case .trouble = moments.first?.content {
            return Timeline(entries: moments, policy: .after(Date().addingTimeInterval(15 * 60)))
        }
        return Timeline(entries: moments, policy: .never)
    }

    private static func moments(_ choice: ChooseCodes, _ family: WidgetFamily) async -> [Moment] {
        let count = family == .systemSmall ? 1 : 3
        let chosen = Array([choice.first?.id, choice.second?.id, choice.third?.id].prefix(count))
        let now = Date()
        let reveal = WidgetReveal.shown(at: now)
        do {
            let found = try await VaultBox.shared.runIfMade { vault -> [Moment] in
                let slots = pick(chosen, from: vault.snapshot().items.filter(\.isTimeBased))
                guard !slots.isEmpty else { return [Moment(date: now, content: .nothing)] }
                guard let reveal, slots.contains(where: { $0.id == reveal.id }) else {
                    return [Moment(date: now, content: .codes(slots))]
                }
                var moments: [Moment] = []
                var from = now
                while from < reveal.until, moments.count < 30 {
                    let code = try vault.codeAt(id: reveal.id, nowMs: CodeClock.ms(from))
                    let until = min(Date(timeIntervalSince1970: Double(code.validUntilMs) / 1000), reveal.until)
                    guard until > from else { break }
                    let shown = Moment.Shown(digits: otpSpaced(code: code.code), from: from, until: until)
                    let with = slots.map { slot in
                        var slot = slot
                        if slot.id == reveal.id { slot.shown = shown }
                        return slot
                    }
                    moments.append(Moment(date: from, content: .codes(with)))
                    from = until
                }
                moments.append(Moment(date: from, content: .codes(slots)))
                return moments
            }
            return found ?? [Moment(date: now, content: .nothing)]
        } catch {
            return [Moment(date: now, content: .trouble)]
        }
    }

    /// The chosen codes in their places; an empty place, and one whose code is gone, gets the next code of the list.
    private static func pick(_ chosen: [String?], from items: [OtpItem]) -> [Moment.Slot] {
        var rest = items.filter { !chosen.contains($0.id) }
        return chosen.compactMap { id -> Moment.Slot? in
            let item: OtpItem
            if let id, let found = items.first(where: { $0.id == id }) {
                item = found
            } else if !rest.isEmpty {
                item = rest.removeFirst()
            } else {
                return nil
            }
            return Moment.Slot(id: item.id, service: item.service, letter: item.letter, tone: item.tone)
        }
    }

    /// For the gallery, where no name of the person belongs.
    private static func example(_ family: WidgetFamily) -> Moment {
        let slots = [Moment.Slot(id: "1", service: "Northwind CRM", letter: "N", tone: 1),
                     Moment.Slot(id: "2", service: "Billing portal", letter: "B", tone: 2),
                     Moment.Slot(id: "3", service: "Family photos", letter: "F", tone: 3)]
        return Moment(date: Date(), content: .codes(Array(slots.prefix(family == .systemSmall ? 1 : 3))))
    }
}
