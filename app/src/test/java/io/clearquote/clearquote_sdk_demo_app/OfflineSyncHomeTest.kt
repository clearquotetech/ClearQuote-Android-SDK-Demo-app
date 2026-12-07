package io.clearquote.clearquote_sdk_demo_app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSyncHomeTest {

    @Test
    fun nothingPending_showsNothingToSync_andDoesNotStart() {
        val decision = manualSyncDecision(pendingCount = 0, syncInProgress = false)

        assertEquals("Nothing to sync", decision.message)
        assertFalse(decision.startSync)
    }

    @Test
    fun syncAlreadyRunning_showsMessage_andDoesNotStartAnother() {
        val decision = manualSyncDecision(pendingCount = 2, syncInProgress = true)

        assertEquals("Offline inspections already syncing", decision.message)
        assertFalse(decision.startSync)
    }

    @Test
    fun pendingAndIdle_startsSync_withoutAMessage() {
        val decision = manualSyncDecision(pendingCount = 2, syncInProgress = false)

        assertNull(decision.message)
        assertTrue(decision.startSync)
    }

    @Test
    fun title_includesThePendingCount_includingZero() {
        assertEquals("Upload due (0)", uploadDueTitle(0))
        assertEquals("Upload due (3)", uploadDueTitle(3))
    }

    @Test
    fun status_isUploadDue_unlessThisCardIsTheCurrentUpload() {
        assertEquals("Upload due", inspectionStatusLabel(matchesCurrentUpload = false, progress = 40))
        assertEquals("Uploading (40%)", inspectionStatusLabel(matchesCurrentUpload = true, progress = 40))
        assertEquals("Uploading (0%)", inspectionStatusLabel(matchesCurrentUpload = true, progress = 0))
        assertEquals("Uploading (100%)", inspectionStatusLabel(matchesCurrentUpload = true, progress = 100))
        assertEquals("Upload due", inspectionStatusLabel(matchesCurrentUpload = true, progress = null))
    }

    @Test
    fun blankDetails_areHidden_andMakeModelUsesOnlyPresentValues() {
        assertNull(detailOrNull(null))
        assertNull(detailOrNull(""))
        assertNull(detailOrNull("   "))
        assertEquals("KA01", detailOrNull(" KA01 "))

        assertNull(makeModelLabel(make = null, model = null))
        assertNull(makeModelLabel(make = " ", model = ""))
        assertEquals("Honda", makeModelLabel(make = "Honda", model = null))
        assertEquals("City", makeModelLabel(make = "", model = "City"))
        assertEquals("Honda City", makeModelLabel(make = "Honda", model = "City"))
    }
}
