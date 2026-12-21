package com.example.derfuchsgevaltmarsch.core.models

import com.example.derfuchsgevaltmarsch.core.platform.KeyValueStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class InMemoryLegalKeyValueStore : KeyValueStore {
    private val map = mutableMapOf<String, String>()
    override fun getString(key: String): String? = map[key]
    override fun putString(key: String, value: String) {
        map[key] = value
    }
}

class LegalDocumentsTest {

    @Test
    fun allLegalDocumentsAreCompleteAndIndexed() {
        assertEquals(LegalDocumentId.entries.size, LegalDocuments.allDocuments.size)
        assertTrue(LegalDocuments.keyAcknowledgments.size >= 4)
        for (id in LegalDocumentId.entries) {
            val doc = LegalDocuments.documentFor(id)
            assertEquals(id, doc.id)
            assertTrue(doc.title.isNotBlank())
            assertTrue(doc.sections.isNotEmpty())
            doc.sections.forEach { section ->
                assertTrue(section.heading.isNotBlank())
                assertTrue(section.body.isNotBlank())
            }
        }
    }

    @Test
    fun acceptLegalAgreementPersistsAndSurvivesPeerSync() {
        val repo = ProfileStoreRepository(InMemoryLegalKeyValueStore())
        val initial = repo.loadInitialState()
        assertFalse(initial.hasAcceptedCurrentLegalAgreement)
        assertEquals(0, initial.legalAgreementAcceptedVersion)

        val accepted = repo.acceptLegalAgreement()
        assertTrue(accepted.hasAcceptedCurrentLegalAgreement)
        assertEquals(LegalDocuments.CURRENT_AGREEMENT_VERSION, accepted.legalAgreementAcceptedVersion)
        assertTrue(accepted.legalAgreementAcceptedAtEpochMillis > 0L)

        // Reloading from store preserves acceptance
        val reloaded = repo.loadState()
        assertTrue(reloaded.hasAcceptedCurrentLegalAgreement)
        assertEquals(accepted.legalAgreementAcceptedAtEpochMillis, reloaded.legalAgreementAcceptedAtEpochMillis)

        // Syncing a newer state from a watch that hasn't accepted yet never revokes acceptance
        val remoteNewerUnaccepted = ProfileStoreState.defaultState().copy(
            nightMode = NightModePreference.RED_NIGHT_VISION,
            legalAgreementAcceptedVersion = 0,
            legalAgreementAcceptedAtEpochMillis = 0L,
            updatedAtEpochMillis = accepted.updatedAtEpochMillis + 60_000L,
        )
        val merged = repo.applySyncedJson(repo.toJson(remoteNewerUnaccepted))
        assertNotNull(merged)
        assertEquals(NightModePreference.RED_NIGHT_VISION, merged.nightMode)
        assertTrue(merged.hasAcceptedCurrentLegalAgreement)
        assertEquals(LegalDocuments.CURRENT_AGREEMENT_VERSION, merged.legalAgreementAcceptedVersion)
    }
}
