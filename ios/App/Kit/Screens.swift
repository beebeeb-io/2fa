import Accessibility
import SwiftUI

/// Nothing here yet: an icon, a title, a sentence and what to do about it.
struct EmptyScreen<Actions: View>: View {
    @Environment(\.theme) private var t
    let icon: String
    let title: LocalizedStringResource
    var text: LocalizedStringResource? = nil
    @ViewBuilder var actions: () -> Actions

    init(icon: String, title: LocalizedStringResource, text: LocalizedStringResource? = nil, @ViewBuilder actions: @escaping () -> Actions) {
        self.icon = icon; self.title = title; self.text = text; self.actions = actions
    }

    var body: some View {
        VStack(spacing: Space.lg) {
            IconTile(icon: icon, size: 56)
            VStack(spacing: 6) {
                Text(title).font(.title3.weight(.semibold)).foregroundStyle(t.text).accessibilityAddTraits(.isHeader)
                if let text { Text(text).font(.body).foregroundStyle(t.textSecondary) }
            }
            .multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
            actions()
        }
        .padding(.horizontal, Space.xl).padding(.vertical, Space.xxl)
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .contain)
    }
}

extension EmptyScreen where Actions == EmptyView {
    init(icon: String, title: LocalizedStringResource, text: LocalizedStringResource? = nil) {
        self.init(icon: icon, title: title, text: text) { EmptyView() }
    }
}

/// It worked: a green check, a title and what follows from it.
struct DoneScreen<Content: View, Actions: View>: View {
    @Environment(\.theme) private var t
    @ScaledMetric(relativeTo: .title) private var side: CGFloat = 72
    let title: String
    @ViewBuilder var content: () -> Content
    @ViewBuilder var actions: () -> Actions

    init(title: String, @ViewBuilder content: @escaping () -> Content, @ViewBuilder actions: @escaping () -> Actions) {
        self.title = title; self.content = content; self.actions = actions
    }

    var body: some View {
        PageScroll {
            VStack(spacing: Space.lg) {
                Image(systemName: "checkmark").font(.system(size: side * 0.42, weight: .semibold)).foregroundStyle(t.greenText)
                    .frame(width: side, height: side)
                    .background(t.greenTint, in: RoundedRectangle(cornerRadius: side * 0.25, style: .continuous)).accessibilityHidden(true)
                Text(verbatim: title).font(.title2.weight(.bold)).foregroundStyle(t.text)
                    .multilineTextAlignment(.center).accessibilityAddTraits(.isHeader)
                content()
            }
            .frame(maxWidth: .infinity).padding(.top, Space.xxl)
        } bottom: { actions() }
    }
}

/// A page that is no list: scrolling content, and the buttons at the bottom. At very large text the buttons scroll along.
struct PageScroll<Content: View, Bottom: View>: View {
    @Environment(\.theme) private var t
    @Environment(\.dynamicTypeSize) private var size
    @ViewBuilder var content: () -> Content
    @ViewBuilder var bottom: () -> Bottom

    init(@ViewBuilder content: @escaping () -> Content, @ViewBuilder bottom: @escaping () -> Bottom) {
        self.content = content; self.bottom = bottom
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Space.xl) {
                content()
                if size.isAccessibilitySize { VStack(spacing: Space.sm) { bottom() } }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, Space.lg).padding(.vertical, Space.lg)
        }
        .scrollBounceBehavior(.basedOnSize)
        .background(t.bg)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if !size.isAccessibilitySize {
                VStack(spacing: Space.sm) { bottom() }
                    .padding(.horizontal, Space.lg).padding(.bottom, Space.sm).padding(.top, Space.sm)
                    .frame(maxWidth: .infinity).background(t.bg)
            }
        }
    }
}

/// A field with its label above it and its error under it.
struct LabelledField<Field: View>: View {
    @Environment(\.theme) private var t
    let label: LocalizedStringResource
    var error: String? = nil
    var hint: LocalizedStringResource? = nil
    /// This is the field being typed in: a line of ink around it.
    var focused = false
    @ViewBuilder var field: () -> Field

    init(_ label: LocalizedStringResource, error: String? = nil, hint: LocalizedStringResource? = nil, focused: Bool = false,
         @ViewBuilder field: @escaping () -> Field) {
        self.label = label; self.error = error; self.hint = hint; self.focused = focused; self.field = field
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label).font(.footnote.weight(.medium)).foregroundStyle(t.textSecondary).accessibilityHidden(true)
            field()
                .font(.body)
                .accessibilityLabel(Text(label))
                .accessibilityHint(Text(verbatim: error ?? ""))
                .padding(.horizontal, 14).padding(.vertical, Space.sm).frame(minHeight: 48)
                .background(t.card, in: RoundedRectangle(cornerRadius: Radius.field))
                .overlay(RoundedRectangle(cornerRadius: Radius.field)
                    .strokeBorder(error != nil ? t.red : focused ? t.text : t.cardBorder, lineWidth: error != nil || focused ? 1.5 : 1))
            if error != nil { ErrorLine(text: error) } else if let hint { Text(hint).font(.footnote).foregroundStyle(t.textSecondary) }
        }
        .onChange(of: error) { _, now in
            if let now { AccessibilityNotification.Announcement(now).post() }
        }
    }
}

/// A password with the eye beside it.
struct PasswordField<Place: Hashable>: View {
    @Environment(\.theme) private var t
    @Binding var text: String
    /// A password that is made here, not one that exists already.
    var new = false
    let id: String
    /// The keyboard of the screen, and which place in it is this field.
    let focus: FocusState<Place>.Binding
    let place: Place
    var onSubmit: () -> Void = {}
    @State private var shown = false

    var body: some View {
        HStack(spacing: Space.sm) {
            Group {
                if shown { TextField("", text: $text) } else { SecureField("", text: $text) }
            }
            .textContentType(new ? .newPassword : .password)
            .textInputAutocapitalization(.never).autocorrectionDisabled()
            .submitLabel(.go).onSubmit(onSubmit)
            .focused(focus, equals: place)
            .accessibilityLabel(Text("Password"))
            .accessibilityIdentifier(id)
            Button {
                let typing = focus.wrappedValue == place
                shown.toggle()
                // Another field takes its place; the keyboard goes along.
                if typing { Task { @MainActor in focus.wrappedValue = place } }
            } label: {
                Image(systemName: shown ? "eye.slash" : "eye").foregroundStyle(t.textSecondary)
                    .frame(width: 44, height: 44).contentShape(Rectangle())
            }
            .buttonStyle(.borderless).padding(-10)
            .accessibilityLabel(shown ? Text("Hide the password") : Text("Show the password"))
            .accessibilityIdentifier("\(id)-eye")
        }
        // The name a screen gives this row stays on the row; the field and the eye keep their own.
        .accessibilityElement(children: .contain)
    }
}
