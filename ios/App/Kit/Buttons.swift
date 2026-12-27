import BeebeebAccountKit
import BeebeebUIKit
import SwiftUI

// The buttons and the switch of the app. The shared kit draws them, the same as in every Beebeeb app;
// here they only get the app's own words. The widget has no buttons and leaves this file out.

/// The one main action of a screen: yellow, and grey while it is off or busy.
struct MainButton: View {
    let title: LocalizedStringResource
    var icon: String? = nil
    /// A spinner before the title; the button takes no taps meanwhile.
    var busy = false
    let id: String
    let action: () -> Void

    init(_ title: LocalizedStringResource, icon: String? = nil, busy: Bool = false, id: String, action: @escaping () -> Void) {
        self.title = title; self.icon = icon; self.busy = busy; self.id = id; self.action = action
    }

    var body: some View { BBMainButton(String(localized: title), icon: icon, busy: busy, id: id, action: action) }
}

/// The action beside or under the main one: no yellow, and red words when it takes something away.
struct SecondButton: View {
    let title: LocalizedStringResource
    var icon: String? = nil
    var red = false
    let id: String
    let action: () -> Void

    init(_ title: LocalizedStringResource, icon: String? = nil, red: Bool = false, id: String, action: @escaping () -> Void) {
        self.title = title; self.icon = icon; self.red = red; self.id = id; self.action = action
    }

    var body: some View { BBSecondButton(String(localized: title), icon: icon, red: red, id: id, action: action) }
}

/// Words only: "Later", "Not now", "Sign in to get your codes from your other phone".
struct TextButton: View {
    let title: LocalizedStringResource
    var red = false
    let id: String
    let action: () -> Void

    init(_ title: LocalizedStringResource, red: Bool = false, id: String, action: @escaping () -> Void) {
        self.title = title; self.red = red; self.id = id; self.action = action
    }

    var body: some View { BBTextButton(String(localized: title), red: red, id: id, action: action) }
}

/// The switch of every Beebeeb app: a dark dot on yellow when it is on.
extension ToggleStyle where Self == BBSwitchStyle { static var yellow: BBSwitchStyle { .bbSwitch } }
