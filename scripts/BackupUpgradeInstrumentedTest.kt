package com.santiagorodriguez.countaway.data

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Compiled against both app versions only for the disposable API 33 upgrade run. */
class BackupUpgradeInstrumentedTest {
    @Test fun exportInstalledData() {
        val stage = InstrumentationRegistry.getArguments().getString("upgradeStage")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val repository = CountdownRepository(context)
        when (stage) {
            "before" -> {
                val payload = instrumentation.context.assets.open("upgrade-11.json")
                    .bufferedReader().use { it.readText() }
                assertEquals(8, repository.importPayload(payload, repository.importBaseline().revision))
            }
            "after" -> Unit
            else -> error("Unexpected upgrade stage")
        }
        File(context.filesDir, "export-$stage.json").writeText(repository.exportPayload())
    }
}
