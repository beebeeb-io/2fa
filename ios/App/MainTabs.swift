import SwiftUI

/// Codes and Settings, with the system's round search button beside them.
struct MainTabs: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        @Bindable var app = app
        TabView(selection: $app.tab) {
            Tab("Codes", image: "AppSymbol", value: MainTab.codes) {
                NavigationStack(path: $app.codesPath) { CodesScreen().codesDestinations() }
            }
            .accessibilityIdentifier("tab-codes")
            Tab("Settings", systemImage: "gearshape", value: MainTab.settings) {
                NavigationStack(path: $app.settingsPath) { SettingsScreen().navigationDestination(for: SettingsRoute.self) { settings($0) } }
            }
            .accessibilityIdentifier("tab-settings")
            // Without modifiers: only then does the system set it apart as the round button.
            Tab("Search", systemImage: "magnifyingglass", value: MainTab.search, role: .search) {
                NavigationStack(path: $app.searchPath) { SearchScreen().codesDestinations() }
            }
        }
        .tabViewSearchActivation(.searchTabSelection)
    }

    @ViewBuilder private func settings(_ route: SettingsRoute) -> some View {
        switch route {
        case .backup: BackupScreen()
        case .sync: SyncScreen()
        case .codes: CodeSettingsScreen()
        case .groups: GroupsScreen()
        case .autoFill: AutoFillScreen()
        case .trash: TrashScreen()
        case .help: HelpScreen()
        case .helpPage(let page): HelpPageScreen(page: page)
        case .about: AboutScreen()
        }
    }
}

private extension View {
    func codesDestinations() -> some View {
        navigationDestination(for: CodesRoute.self) { route in
            switch route {
            case .detail(let id): DetailScreen(id: id)
            case .groups: GroupsScreen()
            }
        }
    }
}
