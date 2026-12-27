import AppIntents

/// The edit screen of the widget. Nothing chosen: the first favorite, or the first codes of the list.
struct ChooseCodes: WidgetConfigurationIntent {
    static let title: LocalizedStringResource = "Code"
    static let description = IntentDescription("Which code the widget is for.")

    @Parameter(title: "Code") var first: CodeEntity?
    @Parameter(title: "Second code") var second: CodeEntity?
    @Parameter(title: "Third code") var third: CodeEntity?

    static var parameterSummary: some ParameterSummary {
        When(widgetFamily: .equalTo, .systemSmall) {
            Summary { \.$first }
        } otherwise: {
            Summary {
                \.$first
                \.$second
                \.$third
            }
        }
    }
}

/// A code by the name of its service and its account. iOS keeps what is chosen, so there is never a digit or a key in it.
struct CodeEntity: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Code"
    static let defaultQuery = CodeQuery()

    let id: String
    let service: String
    let account: String

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: "\(service)", subtitle: account.isEmpty ? nil : "\(account)")
    }
}

/// Only time-based codes: a counter code would use up a number each time the widget is drawn.
struct CodeQuery: EntityStringQuery {
    func entities(for identifiers: [CodeEntity.ID]) async throws -> [CodeEntity] {
        try await all().filter { identifiers.contains($0.id) }
    }

    func entities(matching string: String) async throws -> [CodeEntity] {
        try await all().filter {
            $0.service.localizedStandardContains(string) || $0.account.localizedStandardContains(string)
        }
    }

    func suggestedEntities() async throws -> [CodeEntity] { try await all() }

    private func all() async throws -> [CodeEntity] {
        try await VaultBox.shared.runIfMade { vault in
            vault.snapshot().items.filter(\.isTimeBased).map {
                CodeEntity(id: $0.id, service: $0.service, account: $0.account)
            }
        } ?? []
    }
}
