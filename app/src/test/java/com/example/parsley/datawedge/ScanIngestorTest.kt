package com.example.parsley.datawedge

import com.example.parsley.data.FakeScanDao
import com.example.parsley.data.ScanRecord
import com.example.parsley.data.ScanRepository
import com.example.parsley.data.groupHibcPairs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Duplicate and HIBC pairing rules of [ScanIngestor]. HIBC vectors are ANSI/HIBC 2.6 examples
 * (§4.3: primary with check 'G', its secondary with link 'G', and the concatenated form).
 */
class ScanIngestorTest {

    private val primary = "+A123BJC5D6E71G"
    private val secondary = "+\$\$52001510X3GD"
    private val concatenated = "+A123BJC5D6E71/\$\$52001510X3C"
    private val otherSecondary = "+\$A1234GU" // also link G, different lot

    private val dao = FakeScanDao()
    private val repository = ScanRepository(dao)
    private var session = "s1"
    private var preventDuplicates = true
    private var time = 1_000L

    private val ingestor = ScanIngestor(
        repository = repository,
        preventDuplicates = { preventDuplicates },
        sessionIdProvider = { session },
        clock = { time++ },
    )

    private fun scan(raw: String, label: String? = null): Boolean = runBlocking { ingestor.ingest(raw, label) }
    private fun items(): List<ScanRecord> = runBlocking { repository.listAll() }.groupHibcPairs()

    @Test
    fun primaryThenSecondaryBecomeOneItem() {
        assertTrue(scan(primary))
        assertTrue(scan(secondary))

        assertEquals(2, dao.scans.size)
        val (p, s) = dao.scans.values.toList()
        assertEquals(p.id, s.linkedScanId)

        val item = items().single()
        assertEquals("A123BJC5D6E71", item.productId)
        assertEquals("10X3", item.lot)
        assertEquals("2020-01-15", item.expiry)
        assertEquals(listOf(p.id, s.id), item.ids)
        assertFalse(item.needsAttention)
    }

    @Test
    fun secondaryThenPrimaryAlsoPairAndTheNoteMoves() {
        assertTrue(scan(secondary))
        runBlocking { repository.updateNote(dao.scans.keys.single(), "box 3") }
        assertTrue(items().single().isUnpairedHibcSecondary)

        assertTrue(scan(primary))
        val item = items().single()
        assertEquals("A123BJC5D6E71", item.productId)
        assertEquals("box 3", item.note)
        assertEquals("", dao.scans.values.first().note) // nothing hidden on the secondary row
    }

    @Test
    fun pairAndConcatenatedSymbolAreTheSameLabel() {
        scan(primary)
        scan(secondary)
        assertFalse(scan(concatenated))
        assertEquals(2, dao.scans.size)
    }

    @Test
    fun scanningAStoredLabelAgainAsAPairStoresNothing() {
        scan(concatenated)
        assertTrue(scan(primary)) // a primary alone is kept for now ...
        assertFalse(scan(secondary)) // ... and dropped once the pair turns out to be a duplicate
        assertEquals(1, dao.scans.size)
        assertEquals(1, items().size)
    }

    @Test
    fun duplicateHalfWithANoteIsKept() {
        scan(primary)
        scan(secondary)
        scan(primary)
        runBlocking { repository.updateNote(dao.scans.keys.last(), "check") }
        assertFalse(scan(secondary))
        assertEquals(3, dao.scans.size)
    }

    @Test
    fun repeatedPrimariesAreAllKept() {
        assertTrue(scan(primary))
        assertTrue(scan(primary))
        assertEquals(2, items().size)
    }

    @Test
    fun aPrimaryPairsOnlyOnce() {
        scan(primary)
        scan(secondary)
        assertTrue(scan(otherSecondary)) // previous scan is a linked secondary, not a free primary
        val unpaired = items().single { it.linkedScanId == null && it.linked == null }
        assertTrue(unpaired.isUnpairedHibcSecondary)
        assertEquals(ScanRecord.UNPAIRED_SECONDARY, unpaired.problems.first())
    }

    @Test
    fun noPairingAcrossSessions() {
        scan(primary)
        session = "s2"
        scan(secondary)
        assertTrue(dao.scans.values.all { it.linkedScanId == null })
    }

    @Test
    fun withoutDuplicatePreventionEveryPairIsStored() {
        preventDuplicates = false
        repeat(2) {
            assertTrue(scan(primary))
            assertTrue(scan(secondary))
        }
        assertEquals(4, dao.scans.size)
        assertEquals(2, items().size)
        assertTrue(items().all { it.linked != null })
    }

    @Test
    fun gs1DuplicatesAreStillSkipped() {
        val gs1 = "0104049500217668" + "10ABC"
        assertTrue(scan(gs1))
        assertFalse(scan("]d2$gs1"))
        assertEquals(1, dao.scans.size)
    }

    @Test
    fun deletingAnItemDeletesBothRows() {
        scan(primary)
        scan(secondary)
        runBlocking { repository.deleteByIds(items().single().ids) }
        assertTrue(dao.scans.isEmpty())
        assertTrue(dao.fields.isEmpty())
    }

    @Test
    fun secondaryWhosePrimaryIsGoneStandsAlone() {
        scan(primary)
        scan(secondary)
        val primaryId = dao.scans.keys.first()
        runBlocking { repository.delete(primaryId) }
        val item = items().single()
        assertNull(item.linked)
        assertTrue(item.isUnpairedHibcSecondary)
    }
}
