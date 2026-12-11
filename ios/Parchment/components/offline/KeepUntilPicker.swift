import ParchmentKit
import SwiftUI

/// `KeepUntilPicker.vue` as menu items: the presets with their dates, the current one checked, and Pick a date.
struct KeepUntilMenuItems: View {
    let selection: String?
    let choose: (String?) -> Void
    let pickDate: () -> Void

    var body: some View {
        option(t("offlineMaps.keep.forever"), subtitle: nil, day: nil)
        ForEach(KeepUntil.Preset.allCases) { preset in
            let day = preset.day()
            option(t("offlineMaps.keep.\(preset.rawValue)"), subtitle: KeepUntilLabel.short(day), day: day)
        }
        Button("offlineMaps.keep.pick", systemImage: "calendar", action: pickDate)
    }

    private func option(_ title: String, subtitle: String?, day: String?) -> some View {
        Button {
            choose(day)
        } label: {
            if selection == day { Image(systemName: "checkmark") }
            Text(verbatim: title)
            if let subtitle { Text(verbatim: subtitle) }
        }
    }
}

/// Pick a date: a graphical calendar from tomorrow on.
struct KeepUntilDateSheet: View {
    let initial: String?
    let choose: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var date: Date

    init(initial: String?, choose: @escaping (String) -> Void) {
        self.initial = initial
        self.choose = choose
        let tomorrow = KeepUntil.addDays(.now, 1)
        _date = State(initialValue: max(initial.flatMap { KeepUntil.date($0) } ?? tomorrow, tomorrow))
    }

    var body: some View {
        NavigationStack {
            DatePicker("offlineMaps.keep.pick", selection: $date, in: KeepUntil.addDays(.now, 1)..., displayedComponents: .date)
                .datePickerStyle(.graphical)
                .padding(.horizontal, 16)
                .navigationTitle("offlineMaps.keep.title")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("general.save", systemImage: "checkmark") {
                            choose(KeepUntil.localDay(date))
                            dismiss()
                        }
                    }
                    ToolbarItem(placement: .cancellationAction) {
                        Button("general.cancel", systemImage: "xmark", role: .cancel) { dismiss() }
                    }
                }
        }
        .presentationDetents([.medium])
    }
}

/// The short month and day a keep, timetable or update date shows as.
enum KeepUntilLabel {
    static func short(_ day: String) -> String {
        KeepUntil.date(day).map(short) ?? day
    }

    static func short(_ date: Date) -> String {
        date.formatted(.dateTime.month(.abbreviated).day())
    }

    /// The Keep row's trailing value.
    static func value(_ keepUntil: String?) -> String {
        keepUntil.map { t("offlineMaps.keep.until", ["date": short($0)]) } ?? t("offlineMaps.keep.forever")
    }
}
