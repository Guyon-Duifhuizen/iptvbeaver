import SwiftUI

enum BeaverTheme {
    // Primary (indigo-periwinkle)
    static let primary = Color(hex: 0xBAC3FF)
    static let onPrimary = Color(hex: 0x212C61)
    static let primaryContainer = Color(hex: 0x384379)
    static let onPrimaryContainer = Color(hex: 0xDEE1FF)

    // Secondary
    static let secondary = Color(hex: 0xC3C5DD)
    static let onSecondary = Color(hex: 0x2D2F42)
    static let secondaryContainer = Color(hex: 0x434659)
    static let onSecondaryContainer = Color(hex: 0xE0E1F9)

    // Tertiary (warm amber for stars & 4K badge)
    static let tertiary = Color(hex: 0xF0C06C)
    static let onTertiary = Color(hex: 0x422C00)
    static let tertiaryContainer = Color(hex: 0x5F4100)
    static let onTertiaryContainer = Color(hex: 0xFFDEA8)

    // Brand accent ("Beaver" text)
    static let brandBlue = Color(hex: 0x4C90F0)

    // Error
    static let error = Color(hex: 0xFFB4AB)
    static let errorContainer = Color(hex: 0x93000A)
    static let onErrorContainer = Color(hex: 0xFFDAD6)

    // Surfaces (graphite hierarchy)
    static let background = Color(hex: 0x121318)
    static let surface = Color(hex: 0x121318)
    static let onSurface = Color(hex: 0xE3E1E9)
    static let onSurfaceVariant = Color(hex: 0xC5C6D0)

    static let surfaceContainerLowest = Color(hex: 0x0D0E13)
    static let surfaceContainerLow = Color(hex: 0x1A1B21)
    static let surfaceContainer = Color(hex: 0x1E1F25)
    static let surfaceContainerHigh = Color(hex: 0x292A30)
    static let surfaceContainerHighest = Color(hex: 0x34343B)

    static let outline = Color(hex: 0x8F909A)
    static let outlineVariant = Color(hex: 0x45464F)

    static let liveRed = Color(hex: 0xFF3B30)
}

extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}
