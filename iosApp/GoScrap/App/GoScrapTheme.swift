import SwiftUI

enum GoScrapTheme {
    // Matches Android GoScrapColors botanical green + crisp white identity
    static let ecoGreen = Color(red: 0x16 / 255.0, green: 0xA3 / 255.0, blue: 0x4A / 255.0)
    static let ecoGreenBright = Color(red: 0x22 / 255.0, green: 0xC5 / 255.0, blue: 0x5E / 255.0)
    static let ecoGreenDark = Color(red: 0x0E / 255.0, green: 0x5A / 255.0, blue: 0x2B / 255.0)
    static let ecoGreenMutedBg = Color(red: 0xE7 / 255.0, green: 0xF7 / 255.0, blue: 0xEE / 255.0)
    static let lightBg = Color(red: 0xF7 / 255.0, green: 0xFA / 255.0, blue: 0xF8 / 255.0)
    static let errorCoral = Color(red: 0xDC / 255.0, green: 0x26 / 255.0, blue: 0x26 / 255.0)
    static let warningAmber = Color(red: 0xD9 / 255.0, green: 0x77 / 255.0, blue: 0x06 / 255.0)
    static let infoBlue = Color(red: 0x02 / 255.0, green: 0x84 / 255.0, blue: 0xC7 / 255.0)

    static func statusColor(for status: String) -> Color {
        switch status.uppercased() {
        case "COMPLETED", "APPROVED", "ACTIVE", "RESOLVED": return ecoGreen
        case "PENDING", "SUBMITTED", "UNDER_REVIEW", "NEEDS_CORRECTION": return warningAmber
        case "ASSIGNED", "ACCEPTED", "IN_PROGRESS", "VERIFIED": return infoBlue
        case "CANCELLED", "REJECTED": return errorCoral
        default: return .secondary
        }
    }
}

struct StatusPillView: View {
    let label: String
    var color: Color = GoScrapTheme.ecoGreen

    var body: some View {
        Text(label)
            .font(.caption2.weight(.bold))
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .foregroundColor(color)
            .background(color.opacity(0.14))
            .clipShape(Capsule())
    }
}
