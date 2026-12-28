package care.eleva.peediary.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import care.eleva.peediary.core.model.DiaryEntry
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.entry.FormState

enum class Tab { Today, History }

/** Everything that opens over the tabs. One at a time. */
sealed interface Sheet {
    data object AddMenu : Sheet
    data object Goals : Sheet
    data object Export : Sheet
    data object Terms : Sheet
    data object Language : Sheet
    data object ReminderInterval : Sheet
    /** Holds what was typed, so folding the phone or turning it keeps the form as it is. */
    class Form(val form: FormState) : Sheet

    companion object {
        val simple = listOf(AddMenu, Goals, Export, Terms, Language, ReminderInterval)
    }
}

/** Where the user is. */
class Router {
    var tab by mutableStateOf(Tab.Today)
    var showsSettings by mutableStateOf(false)
    var sheet by mutableStateOf<Sheet?>(null)
    /** Counts taps on the tab that is already open: its screen goes to the top. */
    var scrollsToTop by mutableIntStateOf(0)
        private set

    fun select(tab: Tab) { if (this.tab == tab) scrollsToTop += 1 else this.tab = tab }

    fun add(type: EntryType) { sheet = Sheet.Form(FormState.new(type)) }
    fun edit(entry: DiaryEntry) { sheet = Sheet.Form(FormState.editing(entry)) }
    fun close() { sheet = null }

    fun reset() {
        tab = Tab.Today
        showsSettings = false
        sheet = null
    }
}
