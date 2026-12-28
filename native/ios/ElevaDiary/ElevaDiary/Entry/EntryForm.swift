import ElevaCore
import SwiftUI

/// One form to log an entry and to edit it.
struct EntryForm: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dynamicTypeSize) private var typeSize
    /// Kept from when the form opened: deleting the entry must not change the
    /// form while it slides away.
    @State private var original: DiaryEntry?
    @State private var initial: EntryDraft
    @State private var draft: EntryDraft
    @State private var alert: Alert?
    @State private var showsExactAmount: Bool
    @State private var showsHistory = false
    /// A second tap on Save, while the form slides away, must not save twice.
    @State private var isSaved = false
    @FocusState private var focus: Field?

    private enum Field { case amount, notes }
    private enum Alert { case discard, delete, amountMissing, refused }

    init(_ type: EntryType) {
        self.init(EntryDraft(type, at: .now), original: nil)
    }
    init(editing entry: DiaryEntry) {
        self.init(EntryDraft(entry), original: entry)
    }
    private init(_ draft: EntryDraft, original: DiaryEntry?) {
        _original = State(initialValue: original)
        _initial = State(initialValue: draft)
        _draft = State(initialValue: draft)
        _showsExactAmount = State(initialValue: !draft.exactVolume.isEmpty)
    }

    private var hasChanges: Bool { draft.hasChanges(from: initial) }

    var body: some View {
        let t = app.texts
        NavigationStack {
            ScrollView {
                VStack(spacing: Space.xl) {
                    when
                    switch draft.type {
                    case .urination: visit
                    case .fluid: drink
                    case .leak: leak
                    }
                    notes
                    if let original { editing(original) }
                }
                .padding(Space.lg)
                .column(ContentWidth.reading)
            }
            .scrollDismissesKeyboard(.interactively)
            .background(Color.screen)
            .navigationTitle(t(original == nil ? draft.type.addTitleKey : draft.type.editTitleKey))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(action: cancel) {
                        // Large text needs the width for the title
                        if typeSize.isAccessibilitySize {
                            Label(t("common.cancel"), systemImage: "xmark").labelStyle(.iconOnly)
                        } else {
                            Text(t("common.cancel"))
                        }
                    }
                    .accessibilityIdentifier("form-cancel")
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(t(original == nil ? "common.save" : "detail.update"), action: save)
                        .modifier(ProminentButton())
                        .accessibilityIdentifier("form-save")
                }
                ToolbarItemGroup(placement: .keyboard) {
                    Spacer()
                    Button(t("common.close"), systemImage: "keyboard.chevron.compact.down") { focus = nil }
                }
            }
        }
        .presentationDragIndicator(.hidden)
        .onDismissAttempt(isBlocked: hasChanges, perform: cancel)
        .alert(alertTitle, isPresented: Binding { alert != nil } set: { if !$0 { alert = nil } }, presenting: alert) { alert in
            switch alert {
            case .discard:
                Button(t("common.keepEditing"), role: .cancel) {}
                Button(t("common.discard"), role: .destructive, action: close)
            case .delete:
                Button(t("common.cancel"), role: .cancel) {}
                Button(t("common.delete"), role: .destructive, action: delete)
            case .amountMissing, .refused:
                Button(t("common.ok")) {}
            }
        } message: { alert in
            switch alert {
            case .discard: EmptyView()
            case .delete: Text(t("detail.deleteConfirm"))
            case .amountMissing: Text(t("fluid.amountRequired"))
            case .refused: Text(t("error.saveRefused"))
            }
        }
    }

    private var alertTitle: String {
        switch alert {
        case .discard: app.texts("common.discardChangesTitle")
        case .delete: app.texts("detail.deleteEntry")
        case .amountMissing: app.texts("fluid.amount")
        case .refused, nil: app.texts("common.error")
        }
    }

    // MARK: Actions

    private func close() { app.router.sheet = nil }

    private func cancel() {
        focus = nil
        if hasChanges { alert = .discard } else { close() }
    }

    private func save() {
        focus = nil
        guard !isSaved else { return }
        guard let details = draft.details else { return alert = .amountMissing }
        if let original {
            // Nothing to save is not an edit
            guard hasChanges else { return close() }
            guard app.store.update(original.id, { draft.apply(to: &$0, initial: initial) }) else { return alert = .refused }
        } else {
            guard app.store.add(details, at: draft.date, notes: draft.savedNotes) else { return alert = .refused }
        }
        isSaved = true
        Haptics.success()
        close()
    }

    private func delete() {
        guard let original else { return }
        app.store.delete(original.id)
        Haptics.warning()
        close()
    }

    // MARK: Parts

    private var when: some View {
        FormSection(app.texts("time.when")) {
            // Never in the future, except an entry that already is
            let range = Date.distantPast...max(.now, initial.date)
            AdaptiveRow {
                Label {
                    DatePicker(app.texts("time.date"), selection: $draft.date, in: range, displayedComponents: .date)
                } icon: {
                    Image(systemName: "calendar").foregroundStyle(Color.teal).accessibilityHidden(true)
                }
                Spacer(minLength: 0)
                DatePicker(app.texts("time.time"), selection: $draft.date, in: range, displayedComponents: .hourAndMinute)
            }
            .labelsHidden()
            .labelStyle(DateLabelStyle())
            .padding(.horizontal, Space.lg)
            .padding(.vertical, Space.sm)
            .frame(maxWidth: .infinity, alignment: .leading)
            .card()
        }
    }

    @ViewBuilder private var visit: some View {
        let t = app.texts
        FormSection(t("urination.volume")) {
            ChoiceTiles(
                label: t("urination.volume"), options: VolumeSize.allCases, selection: $draft.volume
            ) { size in
                ChoiceTiles.Option(
                    title: t(size.textKey), detail: size.range, spokenDetail: t(size.spokenRangeKey), symbol: "drop.fill",
                    symbolSize: size.symbolSize
                )
            }
            if original == nil {
                DisclosureLink(text: t("urination.volumePrecise"), isOpen: Binding { showsExactAmount } set: { isOpen in
                    withAnimation(.easeInOut(duration: 0.2)) { showsExactAmount = isOpen }
                    // What is not seen is not saved
                    if isOpen { focus = .amount } else { draft.exactVolume = "" }
                })
                .accessibilityIdentifier("form-exact-amount-toggle")
                .padding(.top, Space.xs)
                if showsExactAmount { amountField($draft.exactVolume, label: t("urination.volumePrecise")) }
            } else {
                // Always in sight, so a saved amount cannot be lost unseen
                Text(t("urination.exactAmount"))
                    .font(.footnote).foregroundStyle(Color.inkSecondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, Space.lg)
                    .padding(.top, Space.sm)
                    .accessibilityHidden(true)
                amountField($draft.exactVolume, label: t("urination.exactAmount"))
            }
        }
        urgency(label: t("urination.urgency"))
        FormSection(t("common.options")) {
            VStack(spacing: 0) {
                toggle(t("urination.hadLeak"), $draft.hadLeak, id: "form-had-leak")
                RowSeparator()
                toggle(t("urination.hadPain"), $draft.hadPain, id: "form-had-pain")
            }
            .card()
        }
    }

    @ViewBuilder private var drink: some View {
        let t = app.texts
        FormSection(t("fluid.drinkType")) { DrinkPicker(selection: $draft.drink) }
        FormSection(t("fluid.amount")) {
            AmountPicker(draft: $draft)
            DisclosureLink(text: t("urination.volumePrecise"), isOpen: Binding { showsExactAmount } set: { isOpen in
                withAnimation(.easeInOut(duration: 0.2)) { showsExactAmount = isOpen }
                focus = isOpen ? .amount : nil
            })
            .accessibilityIdentifier("form-exact-amount-toggle")
            .padding(.top, Space.xs)
            if showsExactAmount {
                amountField($draft.amount, label: spoken(t("fluid.amount"), t("urination.volumePrecise")))
            }
        }
    }

    @ViewBuilder private var leak: some View {
        let t = app.texts
        FormSection(t("leak.severity")) {
            ChoiceTiles(label: t("leak.severity"), options: LeakSeverity.allCases, selection: $draft.severity) { severity in
                let detail = t("leak.\(severity.rawValue)Desc")
                return ChoiceTiles.Option(
                    title: t("leak.\(severity.rawValue)"), detail: detail, spokenDetail: detail, symbol: severity.symbol,
                    color: EntryType.leak.accent.color
                )
            }
        }
        urgency(label: t("leak.urgency"))
        FormSection(t("leak.activity")) { ActivityPicker(selection: $draft.activity) }
    }

    private var notes: some View {
        FormSection(app.texts("urination.notes")) {
            TextField(
                app.texts("urination.notes"), text: $draft.notes,
                prompt: Text(app.texts("common.notesPlaceholder")).foregroundStyle(Color.placeholder), axis: .vertical
            )
            .lineLimit(3...8)
            .focused($focus, equals: .notes)
            .padding(Space.lg)
            .contentShape(.rect)
            .onTapGesture { focus = .notes }
            .card()
            .accessibilityIdentifier("form-notes")
        }
    }

    private func urgency(label: String) -> some View {
        FormSection(label) { UrgencyScale(label: label, selection: $draft.urgency) }
    }

    private func toggle(_ label: String, _ value: Binding<Bool>, id: String) -> some View {
        Toggle(label, isOn: value)
            .tint(.teal)
            .padding(.horizontal, Space.lg)
            .padding(.vertical, Space.sm)
            .frame(minHeight: Space.touch)
            .accessibilityIdentifier(id)
    }

    private func amountField(_ text: Binding<String>, label: String) -> some View {
        HStack {
            TextField(
                label, text: Binding { text.wrappedValue } set: { new in
                    if new != text.wrappedValue { text.wrappedValue = EntryDraft.digits(new) }
                },
                prompt: Text(app.texts("urination.volumePrecisePlaceholder")).foregroundStyle(Color.placeholder)
            )
            .keyboardType(.numberPad)
            .focused($focus, equals: .amount)
            .accessibilityIdentifier("form-exact-amount")
            Text("ml").foregroundStyle(Color.inkSecondary).accessibilityHidden(true)
        }
        .padding(.horizontal, Space.lg)
        .frame(minHeight: Space.touch)
        .card()
    }

    @ViewBuilder private func editing(_ entry: DiaryEntry) -> some View {
        let t = app.texts
        let records = entry.editHistory ?? []
        if !records.isEmpty {
            VStack(spacing: Space.xs) {
                DisclosureLink(text: "\(t("detail.editHistory")) (\(app.formats.number(records.count)))", isOpen: $showsHistory.animation())
                if showsHistory { EditHistory(records: records) }
            }
        }
        Button { alert = .delete } label: {
            Label(t("detail.deleteEntry"), systemImage: "trash")
                .font(.body.weight(.medium))
                .foregroundStyle(Color.destructive)
                .padding(.vertical, Space.md)
                .frame(maxWidth: .infinity, minHeight: 50)
                .card()
        }
        .buttonStyle(.dim)
        .accessibilityIdentifier("form-delete")
    }
}

/// The system's filled look for the button that saves.
private struct ProminentButton: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26, *) { content.buttonStyle(.glassProminent) } else { content }
    }
}

/// The calendar icon beside a date picker, in one line.
private struct DateLabelStyle: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: Space.md) {
            configuration.icon
            configuration.title
        }
    }
}

/// A title and what it is about.
struct FormSection<Content: View>: View {
    let title: String
    @ViewBuilder let content: Content
    init(_ title: String, @ViewBuilder content: () -> Content) {
        self.title = title
        self.content = content()
    }
    var body: some View {
        VStack(spacing: Space.sm) {
            SectionTitle(title)
            content
        }
    }
}

private extension VolumeSize {
    var range: String {
        switch self {
        case .small: "< 100 ml"
        case .medium: "100–300 ml"
        case .large: "> 300 ml"
        }
    }
    var spokenRangeKey: String {
        switch self {
        case .small: "a11y.forms.volumeSmallRange"
        case .medium: "a11y.forms.volumeMediumRange"
        case .large: "a11y.forms.volumeLargeRange"
        }
    }
    var symbolSize: CGFloat {
        switch self {
        case .small: 14
        case .medium: 21
        case .large: 28
        }
    }
}
