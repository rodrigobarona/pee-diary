import Foundation
import Testing
@testable import ElevaCore

@Suite("Shared contract")
struct SharedContractTests {
    let shared = Contract.shared

    @Test func entries() {
        for item in shared["entries"]!.list {
            let entry = DiaryEntry(json: item["value"]!)
            #expect((entry != nil) == item["valid"]!.boolValue!, "\(item["name"]!.text)")
        }
    }

    @Test func readingBackups() throws {
        for item in shared["backups"]!.list {
            let name = item["name"]!.text
            let expected = item["expected"]!
            let result = Result { () throws(Backup.ReadError) in try Backup(reading: Data(item["text"]!.text.utf8)) }
            switch result {
            case .failure(let error):
                #expect(expected["error"]?.stringValue == "\(error)", "\(name)")
            case .success(let backup):
                #expect(expected["ok"] == .bool(true), "\(name)")
                #expect(Double(backup.skippedEntries) == expected["skippedEntries"]?.numberValue, "\(name)")
                let current = DiaryData(settings: DiarySettings(json: item["current"]!))
                let imported = backup.replacing(current)
                let settings = imported.settings.json
                #expect(JSONValue.array(imported.entries.map(\.json)) == expected["imported"]!["entries"], "\(name)")
                for key in ["goals", "goalHistory", "language"] {
                    #expect(settings[key] == expected["imported"]![key], "\(name): \(key)")
                }
            }
        }
    }

    @Test func writingBackups() throws {
        for item in shared["backupsToWrite"]!.list {
            let state = item["state"]!
            let diary = DiaryData(entries: state["entries"]!.list.compactMap(DiaryEntry.init(json:)), settings: DiarySettings(json: state))
            let file = try Backup.file(of: diary, now: item["now"]!.instant, calendar: Contract.zones[0].calendar)
            #expect(try JSONValue(parsing: file) == item["expected"], "\(item["name"]!.text)")
        }
    }

    @Test func aBackupLeavesOutWhatARestoreWouldRefuse() throws {
        let entry = DiaryEntry(json: shared["edits"]!.list[0]["entry"]!)!
        var wrong = entry
        wrong.details = .fluid(Fluid(drinkType: .water, amount: 0))
        let file = try Backup.file(of: DiaryData(entries: [wrong, entry]), now: .now, calendar: Contract.zones[0].calendar)
        let backup = try Backup(reading: file)
        #expect(backup.entries == [entry] && backup.skippedEntries == 0)
    }

    /// JavaScript writes half of an emoji that was cut as "\ud83d".
    @Test func halfAnEmojiDoesNotSpoilABackup() throws {
        func note(_ text: String) throws -> String? {
            let file = #"{"version":1,"entries":[{"id":"1","timestamp":"2026-12-28T07:10:00Z","type":"fluid","drinkType":"tea","amount":1,"notes":"NOTE"}]}"#
            return try Backup(reading: Data(file.replacingOccurrences(of: "NOTE", with: text).utf8)).entries[0].notes
        }
        #expect(try note(#"a\ud83d b"#) == "a\u{FFFD} b")
        #expect(try note(#"\ude00\ud83d\ude00\ud83d"#) == "\u{FFFD}😀\u{FFFD}")
        // An escaped backslash before a "u" is text
        #expect(try note(#"\\ud83d \ud83d"#) == #"\ud83d "# + "\u{FFFD}")
    }

    @Test func quotesInCSV() {
        #expect(CSVFile.escaped("a\"b") == "\"a\"\"b\"")
        // To Swift, a quote and an accent after it are one character
        #expect(Array(CSVFile.escaped("a\"\u{0301},b").unicodeScalars) == Array("\"a\"\"\u{0301},b\"".unicodeScalars))
    }

    /// The terms the Expo app asks people to accept are the same.
    @Test func termsVersion() throws {
        let constants = try String(contentsOf: Contract.folder.appending(path: "../../constants/legal.ts"), encoding: .utf8)
        #expect(constants.contains("\"\(Legal.termsVersion)\""))
    }

    @Test func plurals() {
        let texts = Texts(.pt)
        func shown(_ count: Int) -> String { texts("export.entryCount", count: count) }
        // Portuguese rules of the system would use the singular for 0
        #expect(shown(0) == texts("export.entryCount.other").replacingOccurrences(of: "{{count}}", with: "0"))
        #expect(shown(1) == texts("export.entryCount.one").replacingOccurrences(of: "{{count}}", with: "1"))
        #expect(shown(2) == texts("export.entryCount.other").replacingOccurrences(of: "{{count}}", with: "2"))
        #expect(shown(0) != shown(1))
    }

    @Test func weekdays() {
        var calendar = Contract.zones[0].calendar
        calendar.firstWeekday = 2
        func labels(_ language: AppLanguage) -> [String] {
            let formats = Formats(language: language, region: "PT", uses24HourClock: true, calendar: calendar)
            return formats.weekdays.map(formats.chartWeekday)
        }
        #expect(labels(.pt) == ["Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom"])
        #expect(labels(.en) == ["M", "T", "W", "T", "F", "S", "S"])
        calendar.firstWeekday = 1
        #expect(labels(.pt).first == "Dom")
    }

    @Test func edits() throws {
        for item in shared["edits"]!.list {
            let entry = DiaryEntry(json: item["entry"]!)!
            // Build the edited entry from its fields, as a form would
            var fields = entry.json.objectValue!
            fields.merge(item["set"]!.objectValue!) { _, new in new }
            for key in item["clear"]!.list { fields[key.text] = nil }
            let expected = item["expected"]!
            let edited = DiaryEntry(json: .object(fields)).flatMap { target in
                entry.edited(at: item["now"]!.instant) { $0 = target }
            }
            #expect((edited != nil) == expected["saved"]!.boolValue!, "\(item["name"]!.text)")
            #expect((edited ?? entry).json == expected["entry"], "\(item["name"]!.text)")
        }
    }

    @Test func anInvalidEditIsRefused() {
        let entry = DiaryEntry(json: shared["edits"]!.list[0]["entry"]!)!
        #expect(entry.edited(at: .now) { $0.details = .fluid(Fluid(drinkType: .water, amount: 0)) } == nil)
    }

    @Test func reminders() {
        for item in shared["reminders"]!.list {
            let settings = ReminderSettings(json: item["stored"])
            #expect(settings.json == item["settings"])
            #expect(settings.times.map(\.id) == item["expected"]!.list.map { $0["id"]!.text })
            #expect(settings.times.map { Double($0.hour) } == item["expected"]!.list.map { $0["hour"]!.numberValue! })
        }
    }

    @Test func goalValues() {
        for item in shared["goalValues"]!.list {
            #expect(DailyGoals(json: item["stored"]).json == item["expected"])
        }
    }

    @Test func greetings() {
        for item in shared["greetings"]!.list {
            let language = AppLanguage(rawValue: item["language"]!.text)!
            #expect((0..<24).map { Greeting(hour: $0, language: language).rawValue } == item["byHour"]!.list.map(\.text))
        }
    }

    @Test func launch() {
        let launch = shared["launch"]!
        for item in launch["cases"]!.list {
            let state = item["state"]!
            let action = LaunchAction(
                hasCompletedOnboarding: state["hasCompletedOnboarding"]!.boolValue!,
                termsAcceptedVersion: state["termsAcceptedVersion"]!.stringValue,
                opensAddMenu: state["openAddMenuOnLaunch"]!.boolValue!,
                currentTerms: launch["currentTerms"]!.text
            )
            #expect(item["expected"] == (action == .none ? .null : .string(action.rawValue)) || item["expected"] == .string(action.rawValue))
        }
    }

    @Test func formats() {
        for item in shared["formats"]!.list {
            let formats = Formats(
                language: AppLanguage(rawValue: item["language"]!.text)!, region: "GB",
                uses24HourClock: item["uses24hourClock"]!.boolValue!, calendar: Contract.zones[0].calendar
            )
            for number in item["numbers"]!.list {
                #expect(formats.number(number["value"]!.numberValue!).plainSpaces == number["text"]!.plainSpaces)
            }
            for range in item["hourRanges"]!.list {
                let text = formats.hours(from: Int(range["start"]!.numberValue!), to: Int(range["end"]!.numberValue!))
                #expect(text.plainHours == range["text"]!.text.plainHours)
            }
        }
    }

    @Test(arguments: AppLanguage.allCases)
    func texts(language: AppLanguage) {
        // The copy in the package must be the shared file
        let texts = Texts(language)
        var count = 0
        func check(_ value: JSONValue, _ path: String) {
            if let text = value.stringValue {
                #expect(texts(path) == text)
                count += 1
            }
            for (key, child) in value.objectValue ?? [:] { check(child, path.isEmpty ? key : "\(path).\(key)") }
        }
        check(Contract.read("strings/\(language.rawValue).json"), "")
        #expect(count == texts.keys.count)
        #expect(texts.keys == Texts(.en).keys)
    }
}

@Suite("Contract by time zone")
@MainActor
struct ZoneContractTests {
    @Test(arguments: Contract.zones)
    func days(zone: Contract.Zone) {
        let days = zone["days"]
        for item in days["dayOf"]!.list {
            #expect(Day(item["instant"]!.instant, in: zone.calendar).key == item["day"]!.text)
        }
        for item in days["startOf"]!.list {
            #expect(Day(item["day"]!.text)!.start(in: zone.calendar) == item["instant"]!.instant)
        }
        for item in days["add"]!.list {
            #expect(Day(item["day"]!.text)!.adding(days: Int(item["amount"]!.numberValue!)).key == item["result"]!.text)
        }
        for item in days["valid"]!.list {
            #expect((Day(item["text"]!.text) != nil) == item["valid"]!.boolValue!, "\(item["text"]!.text)")
        }
    }

    @Test(arguments: Contract.zones)
    func streaks(zone: Contract.Zone) {
        for item in zone["streaks"].list {
            let streak = Streak(dates: item["timestamps"]!.list.map(\.instant), now: item["now"]!.instant, calendar: zone.calendar)
            let expected = item["expected"]!
            #expect(Double(streak.currentStreak) == expected["currentStreak"]!.numberValue!, "\(item["name"]!.text)")
            #expect(streak.lastActiveDay?.key == expected["lastActiveDate"]!.stringValue, "\(item["name"]!.text)")
        }
    }

    @Test(arguments: Contract.zones)
    func goals(zone: Contract.Zone) {
        for item in zone["goals"].list {
            let storage = MemoryStorage()
            var now = Date.distantPast
            let environment = DiaryStore.Environment(now: { now }, calendar: { zone.calendar })
            let store = DiaryStore(storage: storage, exports: .temporary, environment: environment)
            for step in item["steps"]!.list {
                now = step["now"]!.instant
                store.setFluidTarget(step["fluidTarget"]!.numberValue)
            }
            let expected = item["expected"]!
            #expect(store.settings.json["goals"] == expected["goals"], "\(item["name"]!.text)")
            #expect(store.settings.json["goalHistory"] == expected["goalHistory"], "\(item["name"]!.text)")
            for day in item["onDay"]!.list {
                let target = store.fluidTarget(on: Day(day["day"]!.text)!)
                #expect(target == day["fluidTarget"]!.numberValue, "\(item["name"]!.text) \(day["day"]!.text)")
            }
        }
    }

    @Test(arguments: Contract.zones)
    func insights(zone: Contract.Zone) {
        let insights = zone["insights"]
        let all = insights["entries"]!.entries
        let settings = DiarySettings(json: insights)
        for item in insights["cases"]!.list {
            let name = item["name"]!.text
            let entries = all.filter { $0.timestamp.text >= item["from"]!.text }.grouped(in: zone.calendar)
            let today = Day(item["today"]!.text)!
            func totals(_ count: Int, before: Int = 0) -> [DayTotals] {
                DayTotals.days(count, endingOn: today.adding(days: -before), entries: entries, calendar: zone.calendar)
            }
            func stats(_ count: Int) -> PeriodStats {
                PeriodStats(totals(count), previous: totals(count, before: count)) {
                    settings.goalHistory.fluidTarget(on: $0, current: settings.goals.fluidTarget, calendar: zone.calendar)
                }
            }
            for (day, expected) in zip(totals(7), item["week"]!["days"]!.list) {
                #expect(day.day.key == expected["day"]!.text)
                #expect(
                    [Double(day.visits), day.fluids, Double(day.leaks), day.output, Double(day.nightVisits)]
                        == ["voids", "fluids", "leaks", "output", "nightVoids"].map { expected[$0]!.numberValue! }, "\(name)"
                )
            }
            #expect(stats(7).contract == item["week"]!["stats"], "\(name)")
            #expect(stats(30).contract == item["month"]!["stats"], "\(name)")
            for variant in item["month"]!["weeks"]!.list {
                let weeks = WeekAverages.weeks(of: totals(30), firstWeekday: Int(variant["weekStartsOn"]!.numberValue!) + 1)
                #expect(weeks.count == variant["weeks"]!.list.count)
                for (week, expected) in zip(weeks, variant["weeks"]!.list) {
                    #expect(week.first.key == expected["first"]!.text && week.last.key == expected["last"]!.text)
                    #expect(week.averageVisits == expected["avgVoids"]!.numberValue!)
                    #expect(week.averageFluids == expected["avgFluids"]!.numberValue!)
                    #expect(Double(week.leaks) == expected["totalLeaks"]!.numberValue!)
                }
            }
        }
    }

    @Test(arguments: Contract.zones)
    func exportRanges(zone: Contract.Zone) {
        let entries = zone["csv"].list[0]["entries"]!.entries
        for item in zone["presets"].list {
            let preset = DayRange.Preset(rawValue: item["preset"]!.text)!
            let range = DayRange(preset, entries: entries, now: item["now"]!.instant, calendar: zone.calendar)
            #expect(range.first == Day(item["start"]!.instant, in: zone.calendar), "\(preset)")
            #expect(range.last == Day(item["end"]!.instant, in: zone.calendar), "\(preset)")
            #expect(range.filter(entries, calendar: zone.calendar).map(\.id) == item["entryIds"]!.list.map(\.text))
        }
        let custom = zone["customRanges"]
        for item in custom["cases"]!.list {
            let range = DayRange(
                first: Day(item["start"]!.instant, in: zone.calendar), last: Day(item["end"]!.instant, in: zone.calendar)
            )
            let ids = range.filter(custom["entries"]!.entries, calendar: zone.calendar).map(\.id)
            #expect(ids == item["entryIds"]!.list.map(\.text))
        }
    }

    @Test(arguments: Contract.zones)
    func csv(zone: Contract.Zone) {
        for item in zone["csv"].list {
            let texts = Texts(AppLanguage(rawValue: item["language"]!.text)!)
            let text = CSVFile.text(of: item["entries"]!.entries, texts: texts, calendar: zone.calendar)
            #expect(Array(text.utf8) == Array(item["expected"]!.text.utf8))
        }
    }

    @Test(arguments: Contract.zones)
    func json(zone: Contract.Zone) throws {
        let item = zone["json"]
        let data = try JSONFile.data(of: item["entries"]!.entries, now: item["now"]!.instant, calendar: zone.calendar)
        #expect(try JSONValue(parsing: data) == item["expected"])
    }

    @Test(arguments: Contract.zones)
    func reports(zone: Contract.Zone) {
        for item in zone["reports"].list {
            let report = Report(contract: item, calendar: zone.calendar)
            let expected = item["days"]!.list
            #expect(report.days.count == expected.count)
            for (day, expected) in zip(report.days, expected) {
                let name = "\(item["name"]!.text), \(item["locale"]!.text), \(day.day.key)"
                #expect(day.date.withoutCommas == expected["date"]!.text.withoutCommas, "\(name)")
                #expect(report.texts("pdf.title") == expected["title"]!.text)
                #expect(report.texts("disclaimer.text") == expected["disclaimer"]!.text)
                #expect(
                    day.rows.map { $0.cells.map(\.plainSpaces) } == expected["rows"]!.list.map { $0.list.map(\.plainSpaces) },
                    "\(name)"
                )
                let totals = expected["totals"]!
                #expect(day.totals == Report.Totals(
                    label: totals["label"]!.text, fluids: totals["fluids"]!.text, visits: totals["voids"]!.text,
                    leaks: totals["leaks"]!.text, pain: totals["pain"]!.text
                ), "\(name)")
            }
        }
    }
}

private extension PeriodStats {
    var contract: JSONValue {
        var fields: [String: JSONValue] = [
            "avgVoids": .number(averageVisits), "avgFluids": .number(averageFluids),
            "fluidGoalDays": .number(Double(daysOnTarget)), "totalDays": .number(Double(days)),
            "nightVoidsTotal": .number(Double(nightVisits)), "avgNightVoids": .number(averageNightVisits),
        ]
        if let comparison {
            fields["voidTrend"] = .string(comparison.visits.rawValue)
            fields["fluidTrend"] = .string(comparison.fluids.rawValue)
            fields["voidDiff"] = .number(comparison.visitsDifference)
            fields["fluidDiff"] = .number(comparison.fluidsDifference)
        }
        return .object(fields)
    }
}

extension Report {
    init(contract item: JSONValue, calendar: Calendar) {
        let language = AppLanguage(rawValue: item["language"]!.text)!
        let device = item["device"]!
        self.init(item["entries"]!.entries, texts: Texts(language), formats: Formats(
            language: language, region: device["regionCode"]!.stringValue,
            uses24HourClock: device["uses24hourClock"]!.boolValue!, calendar: calendar
        ))
    }
}

private extension String {
    /// Portuguese "a.m." is "AM" on Apple's systems, as on the lock screen.
    var plainHours: String { plainSpaces.replacingOccurrences(of: ".", with: "").lowercased() }

    /// "Sunday, 29 March" and "Sunday 29 March" are both correct: which one
    /// depends on the version of the language data.
    var withoutCommas: String { plainSpaces.replacingOccurrences(of: ",", with: "") }
}
