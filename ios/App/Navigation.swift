import Foundation

enum MainTab: Hashable { case codes, settings, search }

/// What Codes and Search can push.
enum CodesRoute: Hashable {
    case detail(String)
    case groups
}

/// What Settings can push.
enum SettingsRoute: Hashable {
    case backup, sync, codes, groups, autoFill, trash, help, about
    case helpPage(HelpPage)
}

enum HelpPage: String, Hashable, CaseIterable { case notAccepted, newPhone, lostPhone, whatWeSee }

/// A code that was scanned, typed or handed over, before it is saved.
struct NewCode {
    enum Origin { case scan, picture, typed, link }
    let code: OtpNewCode
    let origin: Origin
}

enum ScanPurpose: Hashable { case add, googleExport }

/// Where the import starts.
enum ImportStart {
    /// The list of apps.
    case choose
    /// Straight to choosing one of our own backup files.
    case restore
    /// Read already, by the scanner or from pictures.
    case ready(OtpImport)
}

/// The sheets of the app. One place opens them (`AppModel.open`), so that a link, a menu and a banner end up in the same screen.
enum AppSheet: Identifiable {
    case check(NewCode)
    case enterKey
    case importing(ImportStart)
    case makeBackup
    case secondCopy
    case edit(String)
    case moveToGroup([String])
    case addToGroup(String)
    case setupKey(String)
    case newMasterKey

    var id: String {
        switch self {
        case .check(let new): "check-\(ObjectIdentifier(new.code).hashValue)"
        case .enterKey: "enter-key"
        case .importing(.choose): "import"
        case .importing(.restore): "restore"
        case .importing(.ready(let found)): "import-\(ObjectIdentifier(found).hashValue)"
        case .makeBackup: "make-backup"
        case .secondCopy: "second-copy"
        case .edit(let id): "edit-\(id)"
        case .moveToGroup(let ids): "move-\(ids.joined(separator: ","))"
        case .addToGroup(let id): "add-to-\(id)"
        case .setupKey(let id): "setup-key-\(id)"
        case .newMasterKey: "new-master-key"
        }
    }
}

/// What fills the whole screen.
enum AppCover: Identifiable, Hashable {
    case scan(ScanPurpose)
    case emptiedElsewhere
    /// After signing out: keep the codes or not.
    case leaving
    /// The shared sign-in. After it, sync is on.
    case signIn
    case account(GatePage)

    var id: Self { self }
}
