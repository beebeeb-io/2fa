import SwiftUI

enum GroupNameTask: Identifiable, Equatable {
    case new
    case rename(id: String, name: String)

    var id: String { if case .rename(let id, _) = self { id } else { "new" } }
}

extension View {
    /// New group and Rename: the dialog with one field. `onDone` gets the id of the group.
    func groupNameDialog(_ task: Binding<GroupNameTask?>, onDone: @escaping (String) -> Void = { _ in }) -> some View {
        modifier(GroupNameDialog(task: task, onDone: onDone))
    }
}

private struct GroupNameDialog: ViewModifier {
    @Environment(AppModel.self) private var app
    @Binding var task: GroupNameTask?
    let onDone: (String) -> Void

    /// Stays while the dialog fades out, so that its title does not change on the way.
    @State private var current = GroupNameTask.new
    @State private var shown = false
    @State private var name = ""
    @State private var error: String?

    private var isBlank: Bool { name.allSatisfy(\.isWhitespace) }

    func body(content: Content) -> some View {
        content
            .onChange(of: task, initial: true) { _, new in
                guard let new else { return }
                current = new
                if case .rename(_, let old) = new { name = old } else { name = "" }
                error = nil
                shown = true
            }
            .stops($name, at: TextLimit.name)
            .alert(current == .new ? Text("New group") : Text("Rename"), isPresented: $shown) {
                TextField("Name", text: $name).textInputAutocapitalization(.sentences)
                    .accessibilityIdentifier("group-name")
                Button("Cancel", role: .cancel) { task = nil }.accessibilityIdentifier("group-name-cancel")
                Button("Save") { save() }.disabled(isBlank).accessibilityIdentifier("group-name-save")
            } message: {
                if let error { Text(verbatim: error) }
            }
    }

    private func save() {
        guard !isBlank else { task = nil; return }
        let name = name
        let work = current
        Task {
            do {
                let id = try await app.change { vault -> String in
                    switch work {
                    case .new:
                        return try vault.addGroup(name: name)
                    case .rename(let id, _):
                        try vault.renameGroup(id: id, name: name)
                        return id
                    }
                }
                task = nil
                onDone(id)
            } catch OtpError.NotFound {
                task = nil
                app.sayFailed(String(localized: "This group is no longer here."))
            } catch let trouble {
                // A button always closes the system's dialog: it comes back with the reason and what was typed.
                error = Words.text(for: trouble)
                try? await Task.sleep(for: .milliseconds(400))
                shown = true
            }
        }
    }
}
