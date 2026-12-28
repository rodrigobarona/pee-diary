package care.eleva.peediary

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.LocaleList
import care.eleva.peediary.app.AppModel
import care.eleva.peediary.core.files.ExportFolder
import care.eleva.peediary.core.model.AppLanguage
import care.eleva.peediary.core.storage.DiaryStore
import care.eleva.peediary.data.SqliteStorage
import care.eleva.peediary.data.deviceFormats
import care.eleva.peediary.reminders.ReminderScheduler
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope

/** Holds the diary for as long as the process lives, whatever happens to the screen. */
class ElevaDiaryApp : Application() {
    private var model: AppModel? = null

    /** `intent` can ask a debug build for a made-up diary; see TestDiary. */
    fun model(intent: Intent?): AppModel {
        testModel(this, intent)?.let { model = it }
        return model ?: newModel().also { model = it }
    }

    private fun newModel(): AppModel {
        val scope = MainScope()
        val exports = ExportFolder(File(cacheDir, "exports"))
        val store = DiaryStore(SqliteStorage(this), exports, DiaryStore.Environment(), scope, Dispatchers.IO)
        return newModel(store, exports, scope, ReminderScheduler(this))
    }

    fun newModel(store: DiaryStore, exports: ExportFolder, scope: CoroutineScope, reminders: ReminderScheduler?) =
        AppModel(store, exports, scope, reminders, { deviceFormats(this, it) }, ::tellTheSystem)

    /** TalkBack speaks, and the system's own dialogs are written, in the language chosen in the app. */
    private fun tellTheSystem(language: AppLanguage) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val manager = getSystemService(android.app.LocaleManager::class.java)
        // Nothing to say while the phone's own language is the one
        val now = manager.applicationLocales.takeUnless { it.isEmpty } ?: manager.systemLocales
        if (now[0]?.language != language.code) manager.applicationLocales = LocaleList.forLanguageTags(language.code)
    }
}
