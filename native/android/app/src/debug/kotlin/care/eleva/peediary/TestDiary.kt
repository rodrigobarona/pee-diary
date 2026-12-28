package care.eleva.peediary

import android.content.Intent
import care.eleva.peediary.app.AppModel
import care.eleva.peediary.core.files.ExportFolder
import care.eleva.peediary.core.model.*
import care.eleva.peediary.core.rules.Legal
import care.eleva.peediary.core.storage.DiaryChange
import care.eleva.peediary.core.storage.DiaryStorage
import care.eleva.peediary.core.storage.DiaryStore
import care.eleva.peediary.core.storage.SavedDiary
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope

/**
 * Made-up diaries for UI tests, screenshots and trying the app by hand. The
 * real diary is then not touched:
 *
 *     adb shell am start -S -n care.eleva.peediary.debug/care.eleva.peediary.MainActivity --es DIARY demo
 *
 * - `new`: the first launch
 * - `empty`: the welcome screens finished, nothing logged
 * - `demo`: two months of entries
 * - `failed`: a diary that cannot be read
 * - `damaged`: a demo diary with entries that could not be read
 *
 * DIARY_LANGUAGE is en, es or pt. DIARY_OPENS_MENU 1 keeps "Open add menu on
 * launch" on.
 */
fun testModel(app: ElevaDiaryApp, intent: Intent?): AppModel? {
    val kind = intent?.getStringExtra("DIARY") ?: return null
    val isNew = kind == "new"
    val hasEntries = kind == "demo" || kind == "damaged"
    val change = Instant.now().minus(40, ChronoUnit.DAYS)
    val settings = DiarySettings(
        language = codeOf<AppLanguage>(intent.getStringExtra("DIARY_LANGUAGE")) ?: AppLanguage.English,
        fluidTarget = if (hasEntries) 1_500.0 else null,
        goalHistory = if (!hasEntries) emptyList() else listOf(
            GoalChange(Timestamp(change), null, 1_250.0), GoalChange(Timestamp(change.plus(20, ChronoUnit.DAYS)), 1_250.0, 1_500.0),
        ),
        opensAddMenuOnLaunch = isNew || intent.getStringExtra("DIARY_OPENS_MENU") == "1",
        hasCompletedOnboarding = !isNew,
        termsAcceptedVersion = if (isNew) null else intent.getStringExtra("DIARY_TERMS") ?: Legal.TERMS_VERSION,
    )
    val storage = TestStorage(
        SavedDiary(DiaryData(if (hasEntries) demoEntries() else emptyList(), settings), if (kind == "damaged") 2 else 0),
        failsToLoad = kind == "failed", failsToSave = intent.getStringExtra("DIARY_SAVE_FAILS") == "1",
    )
    val scope = MainScope()
    val exports = ExportFolder(File(app.cacheDir, "exports"))
    return app.newModel(DiaryStore(storage, exports, DiaryStore.Environment(), scope, Dispatchers.IO), exports, scope, reminders = null)
}

/** The same every day, up to now: no random numbers. */
fun demoEntries(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), days: Int = 60): List<DiaryEntry> = buildList {
    fun add(day: Int, hour: Int, minute: Int, details: Details, notes: String? = null) {
        val at = now.dayIn(zone).minusDays(day.toLong()).atTime(hour, minute).atZone(zone).toInstant()
        if (at <= now) add(DiaryEntry("demo-$day-$hour-$minute", Timestamp(at), Timestamp(at), details, notes))
    }
    fun visit(volume: VolumeSize, urgency: Int, leak: Boolean = false, pain: Boolean = false, ml: Double? = null) =
        Details.Urination(volume, urgency, leak, pain, ml)
    for (day in (0 until days).reversed()) {
        if (day % 13 == 12) continue
        val shift = (day * 7) % 11
        if (day % 3 == 0) add(day, 2, 40 + shift, visit(VolumeSize.Medium, 4))
        add(day, 7, 5 + shift, visit(VolumeSize.Large, 3, ml = if (day % 4 == 0) 420.0 else null))
        add(day, 7, 30 + shift, Details.Fluid(DrinkType.Coffee, 200.0))
        add(day, 9, 45 + shift, visit(VolumeSize.Small, 2 + day % 3))
        add(day, 10, 20 + shift, Details.Fluid(DrinkType.Water, 500.0))
        add(day, 12, 45 + shift, visit(VolumeSize.Medium, 3, leak = day % 9 == 4))
        add(day, 13, 10 + shift, Details.Fluid(DrinkType.Water, if (day % 2 == 0) 500.0 else 250.0), if (day % 5 == 0) "With lunch" else null)
        if (day % 6 == 1) add(day, 15, 25 + shift, Details.Leak(LeakSeverity.Drops, 3, LeakActivity.Coughing), "At work")
        add(day, 16, 15 + shift, Details.Fluid(DrinkType.Tea, 250.0))
        add(day, 17, 40 + shift, visit(VolumeSize.Medium, 4))
        add(day, 20, 5 + shift, Details.Fluid(if (day % 7 == 2) DrinkType.Alcohol else DrinkType.Juice, 200.0))
        add(day, 22, 35 + shift, visit(VolumeSize.Small, 2, pain = day % 11 == 3))
    }
}

/** Keeps the diary until the app closes. */
class TestStorage(private var saved: SavedDiary?, private var failsToLoad: Boolean = false, private val failsToSave: Boolean = false) : DiaryStorage {
    override fun load(): SavedDiary? = if (failsToLoad) throw IOException("A test") else saved
    override fun save(changes: List<DiaryChange>) { if (failsToSave) throw IOException("A test") }
    override fun erase(keeping: DiarySettings) = Unit
    override fun moveToRecovery() {
        failsToLoad = false
        saved = null
    }
}
