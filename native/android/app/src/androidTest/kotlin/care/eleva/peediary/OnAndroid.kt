package care.eleva.peediary

import android.text.format.DateFormat
import androidx.test.platform.app.InstrumentationRegistry
import care.eleva.peediary.core.ContractChecks
import java.io.File
import java.util.UUID

private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

/** The shared contract, with Android's own language data. */
val contract = ContractChecks(
    { path -> instrumentation.context.assets.open(path).bufferedReader().use { it.readText() } },
    DateFormat::getBestDateTimePattern,
)

fun newFolder() = File(instrumentation.targetContext.cacheDir, "test-${UUID.randomUUID()}")
