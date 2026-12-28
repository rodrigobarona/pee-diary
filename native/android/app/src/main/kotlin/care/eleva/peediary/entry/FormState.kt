package care.eleva.peediary.entry

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import care.eleva.peediary.core.model.DiaryEntry
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.core.storage.DiaryStore
import care.eleva.peediary.design.addTitleKey
import care.eleva.peediary.design.editTitleKey
import java.time.Instant
import java.time.temporal.ChronoUnit

/** An open entry form: what it started with, and what the user did to it. */
class FormState private constructor(
    /** Null for a new entry. As it was when the form opened: deleting the entry must not change the form while it slides away. */
    val original: DiaryEntry?,
    val initial: EntryDraft,
    draft: EntryDraft,
) {
    enum class Question { Discard, Delete, AmountMissing, Refused }

    var draft by mutableStateOf(draft)
    var question by mutableStateOf<Question?>(null)
    var showsExactAmount by mutableStateOf(draft.exactVolume.isNotEmpty())
    var showsHistory by mutableStateOf(false)

    val titleKey: String get() = if (original == null) initial.type.addTitleKey else initial.type.editTitleKey
    val hasChanges: Boolean get() = draft.hasChanges(initial)

    /** A second tap on Save, while the form slides away, must not save twice. */
    private var isDone = false

    /** True when the form can close. */
    fun save(store: DiaryStore): Boolean {
        if (isDone) return true
        val details = draft.details
        if (details == null) {
            question = Question.AmountMissing
            return false
        }
        isDone = when {
            original == null -> store.add(details, draft.at, draft.savedNotes)
            // Nothing to save is not an edit
            !hasChanges -> true
            else -> store.update(original.id) { draft.applyTo(it, initial) }
        }
        if (!isDone) question = Question.Refused
        return isDone
    }

    fun delete(store: DiaryStore) {
        if (!isDone) original?.let { store.delete(it.id) }
        isDone = true
    }

    /** In words the system can keep while the app is closed. */
    fun save(): List<String> = listOf(original?.id.orEmpty(), initial.at.toString()) + draft.save()

    companion object {
        fun new(type: EntryType): FormState = EntryDraft(type, Instant.now().truncatedTo(ChronoUnit.MILLIS)).let { FormState(null, it, it) }
        fun editing(entry: DiaryEntry): FormState = EntryDraft.of(entry).let { FormState(entry, it, it) }

        /** Null when the entry is gone. */
        fun restore(saved: List<String>, entry: (String) -> DiaryEntry?): FormState? {
            val draft = EntryDraft.restore(saved.drop(2)) ?: return null
            val opened = runCatching { Instant.parse(saved[1]) }.getOrNull() ?: return null
            if (saved[0].isEmpty()) return FormState(null, EntryDraft(draft.type, opened), draft)
            val original = entry(saved[0]) ?: return null
            return FormState(original, EntryDraft.of(original), draft)
        }
    }
}
