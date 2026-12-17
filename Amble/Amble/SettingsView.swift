import SwiftUI
import UniformTypeIdentifiers
import AmbleCore

struct SettingsView: View {
    @Bindable var stride: StrideSettings
    @Environment(\.dismiss) private var dismiss
    @State private var showNotice = false
    @State private var showNotificationsOff = false
    @State private var isTransferring = false
    @State private var sharedFile: SharedFile?
    @State private var showImporter = false
    @State private var transferAlert: TransferAlert?
    @AppStorage(Nudges.enabledKey) private var bubblesOn = true
    @AppStorage(Reminder.enabledKey) private var reminderOn = false
    @AppStorage(Reminder.minutesKey) private var reminderMinutes = Reminder.defaultMinutes
    @Bindable private var goalsStore = GoalsStore.shared
    @Bindable private var pad = PadConnection.shared
    @AppStorage(Units.choiceKey, store: Units.store) private var unitChoice: UnitChoice = .automatic
    private var units: Units { Units(choice: unitChoice) }

    var body: some View {
        NavigationStack {
            Form {
                // Every group has a heading. Things to set first, most used at the top; things to read last.
                Section {
                    Stepper(value: $goalsStore.goals.days, in: GoalsStore.dayRange) {
                        Text("Active days per week: \(goalsStore.goals.days)")
                    }
                    Stepper(value: $goalsStore.goals.minutes, in: GoalsStore.minuteRange, step: 10) {
                        Text("Minutes per week: \(goalsStore.goals.minutes)")
                    }
                } header: {
                    Text("Weekly goals")
                } footer: {
                    Text("A week runs from \(weekdayName) to \(lastWeekdayName). An active day is a day with at least one walk. Both goals must be reached to complete it.")
                }

                Section {
                    Toggle("Count outdoor walks", isOn: Binding(
                        get: { goalsStore.countsOutdoorWalks },
                        set: { goalsStore.setOutdoorWalks($0, since: goalsStore.outdoorSince) }))
                    if goalsStore.countsOutdoorWalks {
                        DatePicker("Count walks from", selection: Binding(
                            get: { goalsStore.outdoorSince },
                            set: { goalsStore.setOutdoorWalks(true, since: $0) }),
                                   in: ...Date(), displayedComponents: .date)
                    }
                } header: {
                    Text("Outdoor walks")
                } footer: {
                    Text("Walking and hiking workouts that your Apple Watch or another app saves to Apple Health count like walks on the pad. Steps without a workout do not count.")
                }

                Section {
                    Picker("Source", selection: $stride.source) {
                        ForEach(StrideSettings.Source.allCases) { Text($0.title).tag($0) }
                    }
                    switch stride.source {
                    case .health: healthRows
                    case .height: heightRows
                    case .manual: manualRows
                    }
                } header: {
                    Text("Step length")
                } footer: {
                    Text("The pad does not count steps, so Amble estimates them from distance and belt speed: the slower you walk, the shorter and more frequent your steps are. Enter your step length at normal walking pace. Counts stay approximate.")
                }

                Section {
                    Picker("Units", selection: $unitChoice) {
                        Text("Automatic").tag(UnitChoice.automatic)
                        Text("Metric (km, km/h)").tag(UnitChoice.metric)
                        Text("Imperial (mi, mph)").tag(UnitChoice.imperial)
                    }
                } header: {
                    Text("Display")
                } footer: {
                    Text("Automatic follows your region. The pad itself always works in km/h; Amble only converts what it shows.")
                }

                Section {
                    NavigationLink("App icon") { AppIconView() }
                }

                Section {
                    Toggle("Speech bubbles", isOn: $bubblesOn)
                    Toggle("Daily reminder", isOn: Binding(get: { reminderOn }, set: setReminder))
                    if reminderOn {
                        DatePicker("Remind me at", selection: reminderTime, displayedComponents: .hourAndMinute)
                    }
                } header: {
                    Text("Companion")
                } footer: {
                    Text("Your companion sometimes says something on the Walk screen. The reminder is optional: one short message a day, skipped on days you have already walked. It is scheduled on this phone only.")
                }

                Section {
                    Toggle("Disconnect automatically", isOn: $pad.disconnectsWhenIdle)
                    NavigationLink("Pad compatibility") { CompatibilityView(pad: PadConnection.shared) }
                } header: {
                    Text("Pad")
                } footer: {
                    Text("Some pads accept only one Bluetooth connection. With this option, Amble disconnects from the pad automatically while in the background, as soon as the pad is switched off or nothing has happened for 10 minutes. Then another device can connect. Opening Amble reconnects.")
                }

                Section {
                    Button("Export progress") { export(csv: false) }
                    Button("Import progress") { showImporter = true }
                    Button("Export walks as CSV") { export(csv: true) }
                    if isTransferring {
                        HStack(spacing: 10) { ProgressView(); Text("Preparing...").foregroundStyle(.secondary) }
                    }
                } header: {
                    Text("Your data")
                } footer: {
                    Text("Moves your walks, achievements, companions and goals to another phone, also between Android and iPhone. Import adds what is missing and never removes anything. The CSV file has one line per walk, for a spreadsheet.")
                }
                .disabled(isTransferring)

                Section {
                    Button("Read the safety notice") { showNotice = true }
                    Link("Privacy policy", destination: Links.privacyPolicy)
                } header: {
                    Text("About")
                }
            }
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
            .onChange(of: stride.source) { _, _ in stride.persist() }
            .onChange(of: stride.heightCm) { _, _ in stride.persist() }
            .onChange(of: stride.manualStrideCm) { _, _ in stride.persist() }
            .onChange(of: goalsStore.goals) { _, _ in goalsStore.persist() }
            .onDisappear { stride.confirm() }
            .sheet(item: $sharedFile) { ShareSheet(url: $0.url) }
            .fileImporter(isPresented: $showImporter, allowedContentTypes: [.json, .plainText, .data]) { result in
                importFile(result)
            }
            .alert(transferAlert?.title ?? "", isPresented: Binding(get: { transferAlert != nil }, set: { if !$0 { transferAlert = nil } }),
                   presenting: transferAlert) { _ in
                Button("OK") {}
            } message: { alert in
                Text(alert.message)
            }
            .alert("Notifications are off", isPresented: $showNotificationsOff) {
                Button("Open Settings") {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                }
                Button("Not now", role: .cancel) {}
            } message: {
                Text("To get a daily reminder, allow notifications for Amble in the iOS Settings.")
            }
            .sheet(isPresented: $showNotice) {
                NavigationStack {
                    ScrollView { SafetyNoticeCard().padding() }
                        .navigationTitle("Safety")
                        .navigationBarTitleDisplayMode(.inline)
                        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { showNotice = false } } }
                }
                .presentationDetents([.medium, .large])
            }
        }
    }

    @ViewBuilder private var healthRows: some View {
        if let s = stride.healthStrideMeters {
            LabeledContent("Average in Health", value: units.stepLength(cm: s * 100))
        } else {
            Text("No walking step length found in Apple Health. It needs an iPhone or Apple Watch that has recorded walks, and read access for Amble. Until then your height is used.")
                .font(.footnote).foregroundStyle(.secondary)
        }
        Button("Read from Apple Health again") { Task { await stride.refreshFromHealth() } }
        if stride.healthStrideMeters == nil { heightRows }
    }

    @ViewBuilder private var heightRows: some View {
        Stepper(value: $stride.heightCm, in: StrideSettings.heightRange, step: units.lengthStepCm) {
            Text("Height: \(units.height(cm: stride.heightCm))")
        }
        if let h = stride.healthHeightCm {
            Button("Use height from Health (\(units.height(cm: h)))") { stride.heightCm = h.rounded() }
        }
        Text("Suggested: about 41% of your height.").font(.footnote).foregroundStyle(.secondary)
    }

    @ViewBuilder private var manualRows: some View {
        Stepper(value: $stride.manualStrideCm, in: StrideSettings.strideRange, step: units.lengthStepCm) {
            Text("Step length: \(units.stepLength(cm: stride.manualStrideCm))")
        }
        Group {
            if units.isMetric {
                Text("Typical adults: 60 to 80 cm at normal walking pace. Walk a known distance at that pace and divide it by your steps.")
            } else {
                Text("Typical adults: 24 to 31 inches at normal walking pace. Walk a known distance at that pace and divide it by your steps.")
            }
        }
        .font(.footnote).foregroundStyle(.secondary)
    }

    // MARK: Export and import

    private struct TransferAlert: Identifiable {
        let id = UUID()
        let title: String
        let message: String
    }

    private func export(csv: Bool) {
        isTransferring = true
        Task {
            defer { isTransferring = false }
            do {
                let data: Data
                if csv { data = await ProgressTransfer.exportCSV() } else { data = try await ProgressTransfer.exportData(stride: stride) }
                let name = csv ? ProgressTransfer.fileName("csv", "amble-walks") : ProgressTransfer.fileName("json", "amble-progress")
                sharedFile = SharedFile(url: try ProgressTransfer.temporaryFile(data, name: name))
            } catch {
                transferAlert = TransferAlert(title: String(localized: "Export failed"), message: error.localizedDescription)
            }
        }
    }

    private func importFile(_ result: Result<URL, Error>) {
        guard case .success(let url) = result else { return }
        isTransferring = true
        Task {
            defer { isTransferring = false }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            do {
                let data = try Data(contentsOf: url)
                let r = try await ProgressTransfer.importData(data, stride: stride, queue: pad.healthQueue)
                transferAlert = TransferAlert(title: String(localized: "Imported"),
                                              message: String(localized: "\(r.walksAdded) of \(r.walksInFile) walks in the file were new and have been added."))
            } catch {
                transferAlert = TransferAlert(title: String(localized: "Import failed"), message: error.localizedDescription)
            }
        }
    }

    private var reminderTime: Binding<Date> {
        Binding(
            get: { Calendar.current.date(bySettingHour: reminderMinutes / 60, minute: reminderMinutes % 60, second: 0, of: Date()) ?? Date() },
            set: { date in
                let parts = Calendar.current.dateComponents([.hour, .minute], from: date)
                reminderMinutes = (parts.hour ?? 18) * 60 + (parts.minute ?? 0)
                Task { await Reminder.reschedule() }
            })
    }

    /// Turning the reminder on asks iOS for permission first; if it is refused the switch stays off.
    private func setReminder(_ on: Bool) {
        guard on else {
            reminderOn = false
            Task { await Reminder.reschedule() }
            return
        }
        Task {
            if await Reminder.requestAccess() {
                reminderOn = true
                await Reminder.reschedule()
            } else {
                reminderOn = false
                showNotificationsOff = true
            }
        }
    }

    private var weekdayName: String {
        let c = Calendar.current
        return c.weekdaySymbols[c.firstWeekday - 1]
    }

    private var lastWeekdayName: String {
        let c = Calendar.current
        return c.weekdaySymbols[(c.firstWeekday + 5) % 7]
    }
}
