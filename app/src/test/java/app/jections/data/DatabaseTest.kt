package app.jections.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.jections.data.db.DayRecordEntity
import app.jections.data.db.DaySideEffectEntity
import app.jections.data.db.DosageEntity
import app.jections.data.db.InjectionSiteEntity
import app.jections.data.db.MedicationEntity
import app.jections.data.db.ShotEntity
import app.jections.data.db.SideEffectDefinitionEntity
import app.jections.data.db.JectionsDatabase
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Seed names in tests are just the keys, so no resources are needed. */
private val testNames = SeedNames { _, key -> key.replace('_', ' ').replaceFirstChar { it.uppercase() } }

@RunWith(RobolectricTestRunner::class)
class DatabaseTest {

    private lateinit var db: JectionsDatabase
    private lateinit var catalog: CatalogRepository
    private lateinit var shots: ShotRepository
    private lateinit var days: DayRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), JectionsDatabase::class.java)
            .allowMainThreadQueries().build()
        catalog = CatalogRepository(db)
        shots = ShotRepository(db)
        days = DayRepository(db)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `seeding creates the catalog once and is idempotent`() = runTest {
        catalog.ensureSeeded(testNames)
        val meds = catalog.medications()
        assertEquals(11, meds.size)
        assertEquals(7, catalog.types().size)
        assertEquals(15, catalog.sites().size)
        // 15 visible + 4 hidden + the 7 red flags.
        assertEquals(32, catalog.sideEffects().size)
        // Zepbound, Mounjaro and Tirzepatide each carry the six tirzepatide doses.
        assertEquals(6, catalog.dosagesFor(meds.first { it.name == "Zepbound" }.id).size)
        assertEquals(listOf(0.25, 0.5, 1.0, 2.0), catalog.dosagesFor(meds.first { it.name == "Ozempic" }.id).map { it.strengthMg })

        catalog.ensureSeeded(testNames)
        assertEquals(11, catalog.medications().size)
        assertEquals(15, catalog.sites().size)
    }

    @Test
    fun `a red flag added after the others is still placed beside its anchor`() = runTest {
        catalog.ensureSeeded(testNames)
        val all = catalog.sideEffects().sortedBy { it.sortOrder }
        val neck = all.first { it.name == "Neck lump" }
        val vision = all.first { it.name == "Vision change" }
        // Put the database into the state an install upgraded from the five-flag catalog is in:
        // the new flags appended past the end, the original five already in position.
        val lastOrder = all.maxOf { it.sortOrder }
        catalog.updateSideEffects(listOf(
            neck.copy(sortOrder = lastOrder + 1),
            vision.copy(sortOrder = lastOrder + 2),
        ))

        catalog.ensureSeeded(testNames)

        val after = catalog.sideEffects().sortedBy { it.sortOrder }.map { it.name }
        assertEquals("Neck lump", after[after.indexOf("Hair loss") + 1])
        assertEquals("Vision change", after[after.indexOf("Migraine") + 1])
        // And the flags that were already right did not move away from their anchors.
        assertEquals("Vomiting", after[after.indexOf("Nausea") + 1])
        assertEquals("Low blood sugar", after[after.indexOf("Fatigue") + 1])
    }

    @Test
    fun `an install from before Glemway gets it once and a deleted copy stays deleted`() = runTest {
        catalog.ensureSeeded(testNames)
        // Put the database back the way a release without Glemway left it.
        val dao = db.catalogDao()
        dao.medications().first { it.name == "Glemway" }.let { dao.deleteMedication(it) }
        db.openHelper.writableDatabase.execSQL("DELETE FROM medication_type WHERE id = 'glemway'")
        assertEquals(10, catalog.medications().size)

        catalog.ensureSeeded(testNames)
        val added = catalog.medications().filter { it.name == "Glemway" }
        assertEquals(1, added.size)
        assertTrue(added.single().visible)
        assertEquals(listOf(0.25, 0.5, 1.0, 1.7, 2.4), catalog.dosagesFor(added.single().id).map { it.strengthMg })

        // The user deletes it. The type row is already there, so it is not put back.
        dao.deleteMedication(added.single())
        catalog.ensureSeeded(testNames)
        assertTrue(catalog.medications().none { it.name == "Glemway" })
    }

    @Test
    fun `an investigational medication is seeded switched off`() = runTest {
        catalog.ensureSeeded(testNames)
        val reta = catalog.medications().first { it.name == "Retatrutide" }
        assertFalse("retatrutide shipped enabled beside the approved products", reta.visible)
        // Every approved brand is still on, so this hides the unapproved and the bare-molecule
        // entries rather than thinning the list someone actually picks from.
        val off = catalog.medications().filterNot { it.visible }.map { it.name }.toSet()
        assertEquals(setOf("Retatrutide", "Tirzepatide", "Semaglutide"), off)
    }

    @Test
    fun `a symptom the catalog no longer calls urgent is lowered on an existing install`() = runTest {
        catalog.ensureSeeded(testNames)
        val hypo = catalog.sideEffects().single { it.name == "Low blood sugar" }
        // The state every install that predates the clinical demotion is in.
        db.catalogDao().updateSideEffects(listOf(hypo.copy(isUrgent = true)))

        catalog.ensureSeeded(testNames)

        val after = catalog.sideEffects().single { it.name == "Low blood sugar" }
        // The repair only ever raised a tier, so without the downgrade a new clinical judgement
        // would have reached first-time installs and nobody else.
        assertFalse("low blood sugar kept its warning triangle after the demotion", after.isUrgent)
        assertTrue("it should still carry the information circle", after.isRedFlag)
    }

    @Test
    fun `the emergency tier is a subset of the urgent one and names only the minutes-matter symptoms`() = runTest {
        catalog.ensureSeeded(testNames)
        val defs = catalog.sideEffects()
        val urgent = defs.filter { it.isUrgent }.map { it.name }.toSet()
        val emergency = defs.filter { it.isEmergency }.map { it.name }.toSet()

        // Every emergency symptom is also urgent, so a screen that only checks isUrgent cannot
        // silently drop one; the extra flag only ever strengthens the wording.
        assertTrue("emergency not contained in urgent: ${emergency - urgent}", urgent.containsAll(emergency))
        assertEquals(setOf("Allergic reaction", "Low mood"), emergency)
        assertTrue("every urgent symptom must also be a red flag",
            defs.filter { it.isUrgent }.all { it.isRedFlag })
    }

    @Test
    fun `every flagged symptom is reachable from an anchor and no anchor carries two flags`() = runTest {
        catalog.ensureSeeded(testNames)
        val names = catalog.sideEffects().map { it.name }

        // weaveRedFlags puts each flag at anchor + 1, so two flags on one anchor cannot both
        // land and one silently displaces the other. This caught exactly that when a second
        // symptom was hung off "injection site reaction".
        val anchors = Catalog.redFlagAfter.map { it.first }
        assertEquals("an anchor carries more than one flag", anchors.distinct().size, anchors.size)

        Catalog.redFlagAfter.forEach { (anchorKey, flagKey) ->
            val anchor = names.indexOf(testNames.name("side_effect", anchorKey))
            val flag = names.indexOf(testNames.name("side_effect", flagKey))
            assertTrue("$flagKey should follow $anchorKey, got $anchor then $flag",
                anchor >= 0 && flag == anchor + 1)
        }
    }

    @Test
    fun `a bare molecule entry is seeded off but is left alone once it has been used`() = runTest {
        catalog.ensureSeeded(testNames)
        val generic = catalog.medications().first { it.name == "Tirzepatide" }
        assertFalse("a bare molecule name shipped enabled", generic.visible)

        // Someone on a compounded vial switches it on and logs against it. Re-seeding must not
        // take it away again: hiding a medication out from under its own history would be the
        // app overruling a decision the user actually made.
        db.catalogDao().updateMedication(generic.copy(visible = true))
        shots.save(shotFor(generic.id, generic.name, 10.0))
        catalog.ensureSeeded(testNames)

        assertTrue("a used entry was hidden again",
            catalog.medications().first { it.id == generic.id }.visible)
    }

    @Test
    fun `an investigational medication already enabled and unused is switched off`() = runTest {
        catalog.ensureSeeded(testNames)
        val reta = catalog.medications().first { it.name == "Retatrutide" }
        // Put the database back into the state older installs are in.
        db.catalogDao().updateMedication(reta.copy(visible = true))

        catalog.ensureSeeded(testNames)
        assertFalse(catalog.medications().first { it.name == "Retatrutide" }.visible)
    }

    @Test
    fun `an investigational medication the user has actually used is left alone`() = runTest {
        catalog.ensureSeeded(testNames)
        val reta = catalog.medications().first { it.name == "Retatrutide" }
        db.catalogDao().updateMedication(reta.copy(visible = true))
        shots.save(ShotEntity(
            medicationId = reta.id, medicationName = reta.name, typeId = reta.typeId,
            dosageStrengthMg = 4.0, dosageColorHex = "#2BA59B", occurredAtEpochMs = 1_700_000_000_000L,
            zoneId = "UTC", wasTaken = true, injectionSiteId = null, siteName = null,
            painLevel = null, notes = "", createdAtEpochMs = 1_700_000_000_000L,
            updatedAtEpochMs = 1_700_000_000_000L,
        ))

        catalog.ensureSeeded(testNames)
        // By now this is the user's record of what they took. Hiding it would be the app
        // overruling them about their own history.
        assertTrue(catalog.medications().first { it.name == "Retatrutide" }.visible)
    }

    @Test
    fun `seeded side effects are visible except the optional extras`() = runTest {
        catalog.ensureSeeded(testNames)
        val defs = catalog.sideEffects()
        assertEquals(28, defs.count { it.visible })
        assertEquals(4, defs.count { !it.visible })
    }

    @Test
    fun `red flag side effects are seeded, visible and marked`() = runTest {
        catalog.ensureSeeded(testNames)
        val flagged = catalog.sideEffects().filter { it.isRedFlag }
        assertEquals(Catalog.sideEffectsRedFlag.size, flagged.size)
        assertTrue(flagged.all { it.visible && it.isBuiltIn })
    }

    @Test
    fun `red flags are added to a catalog seeded before they existed`() = runTest {
        // The people who most need them already have a seeded database, so seeding has to top up
        // rather than only populate an empty table.
        (Catalog.sideEffectsVisible + Catalog.sideEffectsHidden).forEach { key ->
            catalog.addSideEffect(testNames.name("side_effect", key))
        }
        assertEquals(0, catalog.sideEffects().count { it.isRedFlag })

        catalog.ensureSeeded(testNames)

        assertEquals(Catalog.sideEffectsRedFlag.size, catalog.sideEffects().count { it.isRedFlag })
        // and running it again adds nothing further
        catalog.ensureSeeded(testNames)
        assertEquals(Catalog.sideEffectsRedFlag.size, catalog.sideEffects().count { it.isRedFlag })
    }

    @Test
    fun `each red flag is seeded next to the symptom it qualifies`() = runTest {
        catalog.ensureSeeded(testNames)
        assertRedFlagsAreAnchored()
    }

    @Test
    fun `red flags appended to the end of an older catalog are moved beside their anchors`() = runTest {
        // Reproduces what the first release of the red flags actually did: append them, which left
        // them below the fold where a clinician reviewing the app concluded they did not exist.
        (Catalog.sideEffectsVisible + Catalog.sideEffectsHidden).forEach { key ->
            catalog.addSideEffect(testNames.name("side_effect", key))
        }
        Catalog.sideEffectsRedFlag.forEach { key ->
            catalog.addSideEffect(testNames.name("side_effect", key))
        }
        catalog.updateSideEffects(
            catalog.sideEffects().map { if (it.name in redFlagNames()) it.copy(isRedFlag = true, isBuiltIn = true) else it },
        )
        assertTrue(catalog.sideEffects().takeLast(Catalog.sideEffectsRedFlag.size).all { it.isRedFlag })

        catalog.ensureSeeded(testNames)

        assertRedFlagsAreAnchored()
    }

    @Test
    fun `an order the user has chosen is left alone`() = runTest {
        catalog.ensureSeeded(testNames)
        val reversed = catalog.sideEffects().reversed()
        catalog.reorderSideEffects(reversed)

        catalog.ensureSeeded(testNames)

        assertEquals(reversed.map { it.name }, catalog.sideEffects().map { it.name })
    }

    private fun redFlagNames() = Catalog.sideEffectsRedFlag.map { testNames.name("side_effect", it) }.toSet()

    private suspend fun assertRedFlagsAreAnchored() {
        val names = catalog.sideEffects().map { it.name }
        Catalog.redFlagAfter.forEach { (anchorKey, flagKey) ->
            val anchor = names.indexOf(testNames.name("side_effect", anchorKey))
            val flag = names.indexOf(testNames.name("side_effect", flagKey))
            assertTrue("$flagKey should follow $anchorKey, got $anchor then $flag", anchor >= 0 && flag == anchor + 1)
        }
    }

    @Test
    fun `deleting a medication keeps its shots with their snapshots`() = runTest {
        catalog.ensureSeeded(testNames)
        val med = catalog.medications().first { it.name == "Zepbound" }
        val id = shots.save(shotFor(med.id, "Zepbound", 7.5, siteId = catalog.sites().first().id))
        assertEquals(1, catalog.shotCountForMedication(med.id))

        assertTrue(catalog.deleteMedication(med))
        val kept = shots.byId(id)!!
        assertNull(kept.medicationId)
        assertEquals("Zepbound", kept.medicationName)
        assertEquals(7.5, kept.dosageStrengthMg, 0.0)
        assertEquals(Catalog.TIRZEPATIDE, kept.typeId)
        // Its dosages are gone with the medication.
        assertTrue(catalog.dosagesFor(med.id).isEmpty())
    }

    @Test
    fun `deleting a site keeps the recorded site name on the shot`() = runTest {
        catalog.ensureSeeded(testNames)
        val site = InjectionSiteEntity(name = "Custom spot", region = "other")
        val siteId = catalog.addSite(site.name, "#2BA59B")
        val med = catalog.medications().first()
        val shotId = shots.save(shotFor(med.id, med.name, 5.0, siteId = siteId, siteName = "Custom spot"))

        catalog.deleteSite(catalog.sites().first { it.id == siteId })
        val kept = shots.byId(shotId)!!
        assertNull(kept.injectionSiteId)
        assertEquals("Custom spot", kept.siteName)
    }

    @Test
    fun `the last visible medication cannot be hidden or deleted`() = runTest {
        catalog.ensureSeeded(testNames)
        val meds = catalog.medications()
        meds.drop(1).forEach { assertTrue(catalog.setMedicationVisible(it, false)) }
        val last = catalog.medications().first { it.visible }
        assertEquals(false, catalog.setMedicationVisible(last, false))
        assertEquals(false, catalog.deleteMedication(last))
        assertEquals(1, catalog.medications().count { it.visible })
    }

    @Test
    fun `duplicate dose strengths are rejected by the database`() = runTest {
        catalog.ensureSeeded(testNames)
        val med = catalog.medications().first()
        val existing = catalog.dosagesFor(med.id).first()
        var failed = false
        try {
            db.catalogDao().insertDosage(DosageEntity(medicationId = med.id, strengthMg = existing.strengthMg, colorHex = "#000000"))
        } catch (e: android.database.sqlite.SQLiteConstraintException) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun `saving a medication replaces its dose list in one go`() = runTest {
        catalog.ensureSeeded(testNames)
        val med = catalog.medications().first { it.name == "Ozempic" }
        val id = catalog.saveMedication(med, listOf(DosageEntity(medicationId = med.id, strengthMg = 1.0, colorHex = "#111111")))
        assertEquals(listOf(1.0), catalog.dosagesFor(id).map { it.strengthMg })
    }

    @Test
    fun `planned shots can be marked taken`() = runTest {
        catalog.ensureSeeded(testNames)
        val med = catalog.medications().first()
        val future = System.currentTimeMillis() + 3 * 86_400_000L
        val id = shots.save(shotFor(med.id, med.name, 5.0, atMs = future).copy(wasTaken = false))
        assertNotNull(shots.earliestPlanned())
        assertNull(shots.latestTaken())

        shots.markTaken(id, nowMs = 1_700_000_000_000L)
        val taken = shots.byId(id)!!
        assertTrue(taken.wasTaken)
        assertEquals(1_700_000_000_000L, taken.occurredAtEpochMs)
        assertNull(shots.earliestPlanned())
        assertNotNull(shots.latestTaken())
    }

    @Test
    fun `a day with nothing left in it is removed`() = runTest {
        val date = LocalDate.of(2026, 2, 3)
        days.setWeight(date, 91.2)
        assertEquals(91.2, days.day(date).record.weightKg!!, 0.0)
        days.setWeight(date, null)
        assertTrue(days.records().isEmpty())
    }

    @Test
    fun `saving a day replaces its side effects`() = runTest {
        catalog.ensureSeeded(testNames)
        val date = LocalDate.of(2026, 2, 3)
        val defs = catalog.sideEffects()
        days.save(DayEntry(
            DayRecordEntity(date = date.toString(), notes = "rough", updatedAtEpochMs = 0),
            listOf(
                DaySideEffectEntity(date = date.toString(), sideEffectId = defs[0].id, name = defs[0].name, severity = 5),
                DaySideEffectEntity(date = date.toString(), sideEffectId = defs[1].id, name = defs[1].name, severity = 2),
            ),
        ))
        assertEquals(2, days.day(date).sideEffects.size)

        days.save(days.day(date).let { it.copy(sideEffects = it.sideEffects.take(1)) })
        assertEquals(1, days.day(date).sideEffects.size)
        assertEquals(1, days.sideEffects().size)
    }

    @Test
    fun `deleting a side effect definition keeps the recorded name`() = runTest {
        catalog.ensureSeeded(testNames)
        val custom = catalog.addSideEffect("Dizzy spells")
        val date = LocalDate.of(2026, 2, 4)
        days.save(DayEntry(
            DayRecordEntity(date = date.toString(), updatedAtEpochMs = 0),
            listOf(DaySideEffectEntity(date = date.toString(), sideEffectId = custom, name = "Dizzy spells", severity = 6)),
        ))
        assertEquals(1, catalog.dayCountForSideEffect(custom))

        catalog.deleteSideEffect(catalog.sideEffects().first { it.id == custom })
        val kept = days.day(date).sideEffects.single()
        assertNull(kept.sideEffectId)
        assertEquals("Dizzy spells", kept.name)
        assertEquals(6, kept.severity)
    }

    @Test
    fun `imported values never overwrite manual entries`() = runTest {
        val date = LocalDate.of(2026, 2, 5)
        days.save(DayEntry(DayRecordEntity(date = date.toString(), weightKg = 90.0, caloriesKcal = null, updatedAtEpochMs = 0), emptyList()))
        val changed = days.mergeImported(mapOf(date to ImportedDay(caloriesKcal = 2100.0, weightKg = 95.0)), nowMs = 1)
        assertEquals(1, changed)
        val record = days.day(date).record
        assertEquals(90.0, record.weightKg!!, 0.0)      // manual value wins
        assertEquals(2100.0, record.caloriesKcal!!, 0.0) // empty field filled
    }

    @Test
    fun `wipe clears user data and keeps built-in types`() = runTest {
        catalog.ensureSeeded(testNames)
        val med = catalog.medications().first()
        shots.save(shotFor(med.id, med.name, 5.0))
        days.setWeight(LocalDate.of(2026, 2, 6), 90.0)

        db.wipeDao().wipeAll()
        assertTrue(shots.all().isEmpty())
        assertTrue(days.records().isEmpty())
        assertTrue(catalog.medications().isEmpty())
        assertEquals(7, catalog.types().size)

        // Seeding restores a usable catalog afterwards.
        catalog.ensureSeeded(testNames)
        assertEquals(11, catalog.medications().size)
    }

    @Test
    fun `reordering sites renumbers them from zero`() = runTest {
        catalog.ensureSeeded(testNames)
        val reversed = catalog.sites().sortedBy { it.sortOrder }.reversed()
        catalog.reorderSites(reversed)
        assertEquals(reversed.map { it.id }, catalog.sites().map { it.id })
        assertEquals((0 until reversed.size).toList(), catalog.sites().map { it.sortOrder })
    }

    @Test
    fun `a day with only carbs or only fibre survives save and mergeImported`() = runTest {
        val carbsDate = LocalDate.of(2026, 2, 10)
        days.save(DayEntry(DayRecordEntity(date = carbsDate.toString(), carbsG = 140.0, updatedAtEpochMs = 1), emptyList()))
        assertEquals(140.0, days.day(carbsDate).record.carbsG!!, 1e-9)
        assertTrue(days.records().any { it.date == carbsDate.toString() })

        val fiberDate = LocalDate.of(2026, 2, 11)
        days.save(DayEntry(DayRecordEntity(date = fiberDate.toString(), fiberG = 28.0, updatedAtEpochMs = 1), emptyList()))
        assertEquals(28.0, days.day(fiberDate).record.fiberG!!, 1e-9)
        assertTrue(days.records().any { it.date == fiberDate.toString() })

        val mergedCarbsDate = LocalDate.of(2026, 2, 12)
        val mergedFiberDate = LocalDate.of(2026, 2, 13)
        val changed = days.mergeImported(
            mapOf(
                mergedCarbsDate to ImportedDay(carbsG = 180.0),
                mergedFiberDate to ImportedDay(fiberG = 32.0),
            ),
            nowMs = 2,
        )
        assertEquals(2, changed)
        assertEquals(180.0, days.day(mergedCarbsDate).record.carbsG!!, 1e-9)
        assertEquals(32.0, days.day(mergedFiberDate).record.fiberG!!, 1e-9)
    }

    @Test
    fun `bulk deleting more than 1000 shots succeeds`() = runTest {
        catalog.ensureSeeded(testNames)
        val med = catalog.medications().first()
        val ids = (1..1050).map { i ->
            shots.save(shotFor(med.id, med.name, 5.0, atMs = 1_700_000_000_000L + i * 60_000L))
        }
        assertEquals(1050, shots.all().size)

        shots.delete(emptyList())
        assertEquals(1050, shots.all().size)

        shots.delete(ids)
        assertTrue(shots.all().isEmpty())
    }

    private fun shotFor(
        medId: Long, name: String, mg: Double, siteId: Long? = null,
        siteName: String? = null, atMs: Long = 1_700_000_000_000L,
    ) = ShotEntity(
        occurredAtEpochMs = atMs, zoneId = "UTC", wasTaken = true, medicationId = medId, medicationName = name,
        typeId = Catalog.TIRZEPATIDE, dosageStrengthMg = mg, dosageColorHex = "#2BA59B",
        injectionSiteId = siteId, siteName = siteName ?: siteId?.let { "Site $it" }, painLevel = null, notes = "",
        createdAtEpochMs = atMs, updatedAtEpochMs = atMs,
    )
}
