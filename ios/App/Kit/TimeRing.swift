import SwiftUI

/// The time a code has left: ink, red in the last seconds. With the seconds inside it when there is room.
struct TimeRing: View {
    @Environment(\.theme) private var t
    @Environment(\.accessibilityReduceMotion) private var still
    @ScaledMetric(relativeTo: .body) private var scale: CGFloat = 1
    let seconds: Int
    /// 1 is full, 0 is over.
    let fraction: Double
    var last = false
    /// 20 on a row, larger on the screen of one code.
    var size: CGFloat = 20
    var showsSeconds = true

    var body: some View {
        let side = size * min(scale, 2)
        let line = max(1.8, side * 0.09)
        ZStack {
            Circle().stroke(t.separator, lineWidth: line)
            Circle().trim(from: 0, to: min(1, max(0, fraction)))
                .stroke(last ? t.redText : t.text, style: StrokeStyle(lineWidth: line, lineCap: .round))
                .rotationEffect(.degrees(-90))
                .animation(still ? nil : .linear(duration: 0.9), value: fraction)
            if showsSeconds {
                Text(verbatim: "\(seconds)")
                    .font(.system(size: side * 0.46, weight: .semibold)).monospacedDigit()
                    .lineLimit(1).minimumScaleFactor(0.5)
                    .foregroundStyle(last ? t.redText : t.textSecondary)
                    .padding(line)
            }
        }
        .frame(width: side, height: side)
        .accessibilityHidden(true)
    }
}
