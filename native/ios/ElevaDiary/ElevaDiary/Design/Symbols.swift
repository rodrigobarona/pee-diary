import ElevaCore
import SwiftUI

/// The SF Symbols of the diary's values. A test checks that each exists.
extension EntryType {
    var symbol: String {
        switch self {
        case .urination: "toilet.fill"
        case .fluid: "waterbottle.fill"
        case .leak: "drop.triangle.fill"
        }
    }
    var accent: Accent {
        switch self {
        case .urination: .teal
        case .fluid: .coral
        case .leak: .red
        }
    }
    /// The colour of chart bars and of the dots in the calendar.
    var fill: Color { self == .fluid ? .coral : accent.color }
}

extension DrinkType {
    var symbol: String {
        switch self {
        case .water: "drop.fill"
        case .coffee: "cup.and.saucer.fill"
        case .tea: "mug.fill"
        case .juice: "takeoutbag.and.cup.and.straw.fill"
        case .alcohol: "wineglass.fill"
        case .other: "ellipsis"
        }
    }
    var accent: Accent {
        switch self {
        case .water: .sky
        case .coffee: .amber
        case .tea: .green
        case .juice: .orange
        case .alcohol: .violet
        case .other: .gray
        }
    }
}

extension LeakSeverity {
    var symbol: String {
        switch self {
        case .drops: "drop"
        case .moderate: "drop.fill"
        case .full: "drop.triangle.fill"
        }
    }
}

extension LeakActivity {
    var symbol: String {
        switch self {
        case .coughing: "lungs.fill"
        case .sneezing: "nose.fill"
        case .laughing: "face.smiling"
        case .exercise: "figure.run"
        case .lifting: "dumbbell.fill"
        case .standing: "figure.stand"
        case .walking: "figure.walk"
        case .sleeping: "bed.double.fill"
        case .other: "ellipsis"
        }
    }
}

extension TimePeriod {
    var symbol: String {
        switch self {
        case .earlyMorning, .night: "moon.stars.fill"
        case .morning: "sunrise.fill"
        case .afternoon: "sun.max.fill"
        case .evening: "sunset.fill"
        }
    }
    var color: Color {
        switch self {
        case .earlyMorning, .night: Accent.indigo.color
        case .morning: Accent.amber.color
        case .afternoon: Accent.orange.color
        case .evening: Accent.violet.color
        }
    }
}
