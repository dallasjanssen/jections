package app.jections.data

import app.jections.data.db.MedicationTypeEntity

/**
 * Built-in medication types, products and doses. PK values come from the cited public sources;
 * see docs/PK_MODEL.md for how each value was chosen.
 */
object Catalog {
    const val TIRZEPATIDE = "tirzepatide"
    const val SEMAGLUTIDE = "semaglutide"
    const val RETATRUTIDE = "retatrutide"
    const val GLEMWAY = "glemway"

    /**
     * Types with no approved product anywhere. They are kept, because someone taking one is better
     * served by a record than by a tool that pretends it does not exist, but choosing one is gated
     * behind an explicit acknowledgement: presented plainly beside Zepbound and Ozempic, complete
     * with a dose ladder and a modelled curve, the app would read as endorsement.
     */
    val investigationalTypeIds = setOf(RETATRUTIDE)

    /**
     * Products named for the molecule rather than a brand, shipped switched off.
     *
     * Three tirzepatide entries with identical dose ladders made the list read as three different
     * medicines, and reviewers predicted "why are there three of my drug?" as a support ticket.
     * They are kept rather than removed because someone on a compounded vial has no brand to
     * pick and genuinely needs one -- but they are the minority case, and a bare molecule name
     * beside a full titration ladder also reads as the app endorsing grey-market sourcing. Off by
     * default, one switch away, is the honest position: available without being advertised.
     */
    val genericProductNames = setOf("Tirzepatide", "Semaglutide")
    const val LIRAGLUTIDE = "liraglutide"
    const val DULAGLUTIDE = "dulaglutide"
    const val CUSTOM = "custom"

    val types: List<MedicationTypeEntity> = listOf(
        MedicationTypeEntity(
            id = TIRZEPATIDE, name = "Tirzepatide", bioavailability = 0.80, tmaxHours = 24.0, halfLifeHours = 120.0,
            timePointsHours = "0,8,24,72,120,336,840",
            note = "Population PK model fitted to 39,644 samples from 5,802 people across 19 trials. " +
                "Absorption rate measured, not inferred; exposure scales with your body weight. " +
                "Label: tmax 8–72 h, half-life ≈ 5 days, bioavailability 80%.",
            publicationTitle = "Schneck K, Urva S. Population pharmacokinetics of the GIP/GLP receptor agonist tirzepatide. CPT Pharmacometrics Syst Pharmacol. 2024;13(3):494–503",
            publicationUrl = "https://doi.org/10.1002/psp4.13099",
            pkStructure = "TWO_COMPARTMENT",
            popKaPerH = 0.0373, popClearanceLPerH = 0.0329, popInterCompartmentalLPerH = 0.126,
            popCentralVolumeL = 2.47, popPeripheralVolumeL = 3.98, popReferenceWeightKg = 70.0,
            popClearanceWeightExponent = 0.8, popVolumeWeightExponent = 1.0,
            isBuiltIn = true,
        ),
        MedicationTypeEntity(
            id = SEMAGLUTIDE, name = "Semaglutide", bioavailability = 0.847, tmaxHours = 48.0, halfLifeHours = 168.0,
            timePointsHours = "0,8,24,100,168,400,1000",
            note = "Population PK model fitted to nine clinical pharmacology trials with frequent sampling. " +
                "Absorption rate measured, not inferred; exposure scales with your body weight. " +
                "Bioavailability 84.7% as estimated by the model (the label states 89%). " +
                "Clearance is the published value for type 2 diabetes; it is about 11% lower without it.",
            publicationTitle = "Overgaard RV, Delff PH, Petri KCC, Anderson TW, Flint A, Ingwersen SH. Population Pharmacokinetics of Semaglutide for Type 2 Diabetes. Diabetes Ther. 2019;10(2):649–662",
            publicationUrl = "https://doi.org/10.1007/s13300-019-0581-y",
            pkStructure = "TWO_COMPARTMENT",
            popKaPerH = 0.0253, popClearanceLPerH = 0.0348, popInterCompartmentalLPerH = 0.304,
            popCentralVolumeL = 3.59, popPeripheralVolumeL = 4.10, popReferenceWeightKg = 85.0,
            popClearanceWeightExponent = 1.01, popVolumeWeightExponent = 0.923,
            isBuiltIn = true,
        ),
        MedicationTypeEntity(
            id = GLEMWAY, name = "Glemway", bioavailability = 0.85, tmaxHours = 48.0, halfLifeHours = 168.0,
            timePointsHours = "0,8,24,72,168,400,1000",
            note = "Estimated from the Glemway label, section 12.3. The pen holds two medicines in equal " +
                "amounts, semaglutide and cagrilintide, and the label gives them almost the same profile: " +
                "peak 1 to 3 days after the dose, half-life about 1 week, bioavailability 89% and 82%, " +
                "clearance 0.039 and 0.038 L/h. One curve therefore stands for both. It uses a simpler " +
                "model than Wegovy or Zepbound because no population analysis of the combination is public, " +
                "and it does not change with your weight because the label found no weight effect.",
            publicationTitle = "FDA prescribing information, Glemway (semaglutide and cagrilintide), 2026, section 12.3",
            publicationUrl = "https://www.accessdata.fda.gov/drugsatfda_docs/label/2026/220573s000lbl.pdf",
            isBuiltIn = true,
        ),
        MedicationTypeEntity(
            id = RETATRUTIDE, name = "Retatrutide", bioavailability = 0.80, tmaxHours = 24.0, halfLifeHours = 144.0,
            timePointsHours = "0,8,24,86,144,368,920",
            note = "Not FDA approved and the least reliable estimate here. Only the half-life (≈ 6 days) " +
                "is published; absorption and bioavailability are assumed to match tirzepatide. " +
                "No population PK analysis exists, so this uses the simpler one-compartment model.",
            publicationTitle = "Jastreboff AM et al. Triple-Hormone-Receptor Agonist Retatrutide for Obesity — A Phase 2 Trial. N Engl J Med 2023;389:514–526",
            publicationUrl = "https://doi.org/10.1056/NEJMoa2301972",
            isBuiltIn = true,
        ),
        MedicationTypeEntity(
            id = LIRAGLUTIDE, name = "Liraglutide", bioavailability = 0.55, tmaxHours = 11.0, halfLifeHours = 13.0,
            timePointsHours = "0,4,12,24,48,72,168",
            note = "Label: maximum concentration 8–12 h after dose, half-life ≈ 13 h, bioavailability ≈ 55%. Usually taken daily.",
            publicationTitle = "FDA prescribing information, Victoza (liraglutide), revised 2023, section 12.3",
            publicationUrl = "https://www.accessdata.fda.gov/drugsatfda_docs/label/2023/022341s039lbl.pdf",
            isBuiltIn = true,
        ),
        MedicationTypeEntity(
            id = DULAGLUTIDE, name = "Dulaglutide", bioavailability = 0.65, tmaxHours = 48.0, halfLifeHours = 120.0,
            timePointsHours = "0,24,72,168,336,504,840",
            note = "Label: tmax 24–72 h (median 48 h), half-life ≈ 5 days, bioavailability 65% (0.75 mg) and 47% (1.5 mg).",
            publicationTitle = "FDA prescribing information, Trulicity (dulaglutide), revised 2019, section 12.3",
            publicationUrl = "https://www.accessdata.fda.gov/drugsatfda_docs/label/2019/125469s023lbl.pdf",
            isBuiltIn = true,
        ),
        MedicationTypeEntity(
            id = CUSTOM, name = "Custom", bioavailability = 1.0, tmaxHours = 24.0, halfLifeHours = 120.0,
            timePointsHours = "0,8,24,72,120,336,840",
            note = "For medications not listed above. Uses generic once-weekly values (24 h to peak, " +
                "5-day half-life, full bioavailability), so its estimate is indicative only.",
            publicationTitle = "User defined",
            publicationUrl = "",
            isBuiltIn = true,
        ),
    )

    data class Product(val name: String, val typeId: String, val dosesMg: List<Double>)

    private val tirzDoses = listOf(2.5, 5.0, 7.5, 10.0, 12.5, 15.0)
    val products: List<Product> = listOf(
        Product("Zepbound", TIRZEPATIDE, tirzDoses),
        Product("Mounjaro", TIRZEPATIDE, tirzDoses),
        Product("Tirzepatide", TIRZEPATIDE, tirzDoses),
        Product("Wegovy", SEMAGLUTIDE, listOf(0.25, 0.5, 1.0, 1.7, 2.4)),
        Product("Ozempic", SEMAGLUTIDE, listOf(0.25, 0.5, 1.0, 2.0)),
        // Each strength is the amount of EACH medicine: 2.4 means 2.4 mg semaglutide and 2.4 mg cagrilintide.
        Product("Glemway", GLEMWAY, listOf(0.25, 0.5, 1.0, 1.7, 2.4)),
        Product("Semaglutide", SEMAGLUTIDE, listOf(0.25, 0.5, 1.0, 1.7, 2.4)),
        Product("Retatrutide", RETATRUTIDE, listOf(1.0, 2.0, 4.0, 8.0, 12.0)),
        Product("Saxenda", LIRAGLUTIDE, listOf(0.6, 1.2, 1.8, 2.4, 3.0)),
        Product("Victoza", LIRAGLUTIDE, listOf(0.6, 1.2, 1.8)),
        Product("Trulicity", DULAGLUTIDE, listOf(0.75, 1.5, 3.0, 4.5)),
    )

    /**
     * Dose palette, ordered so increasing strengths step through clearly different hues. Colors are
     * chosen for contrast against both light and dark surfaces.
     */
    val dosePalette: List<String> = listOf(
        "#2BA59B", "#3A86D4", "#5B5FD6", "#8E52C9", "#C2489A", "#E0604A", "#D9922B", "#6E9F2E",
    )

    fun colorForIndex(i: Int): String = dosePalette[i.mod(dosePalette.size)]

    /** Seeded injection-site colors come from their own ramp (the stomach block below), distinct from [dosePalette]. */
    /** Site keys map to string resources in the seeder; region drives grouping and icons. */
    data class SeedSite(val key: String, val region: String, val colorHex: String?, val isUnknown: Boolean = false)

    val sites: List<SeedSite> = listOf(
        // Stomach zones run clockwise around the navel so ordered rotation moves to a neighbour.
        SeedSite("stomach_upper_left", "stomach", "#0F766E"),
        SeedSite("stomach_upper_mid", "stomach", "#1D4ED8"),
        SeedSite("stomach_upper_right", "stomach", "#9333EA"),
        SeedSite("stomach_mid_right", "stomach", "#BE185D"),
        SeedSite("stomach_lower_right", "stomach", "#B91C1C"),
        SeedSite("stomach_lower_mid", "stomach", "#C2410C"),
        SeedSite("stomach_lower_left", "stomach", "#A16207"),
        SeedSite("stomach_mid_left", "stomach", "#4D7C0F"),
        SeedSite("arm_left", "arm", "#1E7F86"),
        SeedSite("arm_right", "arm", "#2F6CB0"),
        SeedSite("thigh_left", "thigh", "#7448B3"),
        SeedSite("thigh_right", "thigh", "#A83C83"),
        SeedSite("hip_left", "hip", "#C04E3B"),
        SeedSite("hip_right", "hip", "#B57A1F"),
        SeedSite("unknown", "other", null, isUnknown = true),
    )

    /** Side effects seeded visible; the optional ones are seeded hidden so the default list stays short. */
    val sideEffectsVisible = listOf(
        "nausea", "heartburn", "food_noise", "suppressed_appetite", "constipation", "diarrhea", "belching",
        "injection_site_reaction", "mood_swings", "indigestion", "metallic_taste", "stomach_pain",
        "hair_loss", "fatigue", "migraine",
    )
    val sideEffectsHidden = listOf("injection_anxiety", "loose_skin", "muscle_loss", "other")

    /**
     * Symptoms that are a reason to speak to a prescriber rather than simply to record. A clinical
     * reviewer found these either missing or folded into "Stomach pain", which left pancreatitis and
     * gallbladder disease indistinguishable from ordinary queasiness. Selecting one shows an
     * escalation note; the app still offers no diagnosis and no advice beyond "ask someone".
     */
    val sideEffectsRedFlag: List<String> get() = redFlagAfter.map { it.second }

    /**
     * Where each red flag sits: immediately after the ordinary symptom someone would otherwise
     * reach for. Appended to the end of the list instead, they were items 16 to 20 of twenty and
     * only the first cleared the fold -- a specialist nurse read every screen of the app and
     * concluded that hypoglycaemia could not be recorded at all and that abdominal pain was offered
     * as a thing to log and watch. "Stomach pain" was in plain view at position 12 and "Severe
     * abdominal pain" was below the fold at 17, so the list quietly steered people to the milder
     * of the two. Next to its neighbour, each flag is found by someone looking for the ordinary
     * symptom, and the pair reads as a distinction rather than a duplicate.
     *
     * Order matters: a flag may anchor the next one, so each anchor must already be placed.
     */
    val redFlagAfter: List<Pair<String, String>> = listOf(
        "nausea" to "vomiting",
        "stomach_pain" to "severe_abdominal_pain",
        "severe_abdominal_pain" to "upper_right_pain",
        "injection_site_reaction" to "injection_site_lump",
        "fatigue" to "low_blood_sugar",
        // The class carries a boxed warning for medullary thyroid carcinoma and there was no way
        // to record a neck lump or a hoarse voice at all; rapidly worsening retinopathy is a
        // known semaglutide signal and sudden vision change had nowhere to go either. Both were
        // named by a specialist nurse as gaps a user could not work around, since a symptom with
        // no chip is a symptom the app says is not worth recording.
        "migraine" to "vision_change",
        "hair_loss" to "neck_lump",
        // Three more gaps a specialist nurse named, each a symptom with no chip -- and a symptom
        // with no chip is one the app has told the user is not worth recording.
        //
        // An allergic reaction is the only event here that is time-critical in minutes rather
        // than hours, and it is a labelled risk for all four molecules. Being unable to keep
        // fluids down is the commonest serious event in this population: acute kidney injury
        // from volume depletion, which arrives via ordinary vomiting rather than via anything
        // the list already flags. Low mood sat under "Mood swings" with no flag at all.
        "injection_site_lump" to "injection_site_infection",
        "injection_site_infection" to "allergic_reaction",
        "vomiting" to "cannot_keep_fluids",
        // Three more from a consultant endocrinologist, all gaps a user could not work around
        // because the nearest existing chip is the benign version of the same thing.
        //
        // Constipation is on the list and untiered, and nothing bridges it to obstruction --
        // ileus is on both labels and is a real cause of admission. "Cannot keep fluids down"
        // catches the patient who vomits and misses the one losing it the other way, so
        // dehydration needs its own chip off diarrhea. And both injection-site chips are
        // benign-tiered, which leaves spreading redness with fever -- cellulitis, which needs
        // antibiotics -- reading as a lump.
        "constipation" to "no_bowel_movement",
        "diarrhea" to "dehydration",
        "mood_swings" to "low_mood",
    )

    /**
     * The flagged symptoms that need attention the same day rather than at the next appointment.
     *
     * A clinical reviewer put the problem plainly: tapping "Severe abdominal pain" stored a data
     * point and showed a grey line saying the symptom was "worth raising with your prescriber".
     * That is the right register for an injection-site lump and the wrong one for suspected
     * pancreatitis, and giving both the same marker teaches the reader that the marker means
     * nothing. These four are the ones where a delay is the harm: pancreatitis, biliary
     * obstruction, acute retinopathy, and hypoglycaemia.
     *
     * The rest of [redFlagAfter] keeps the milder wording. Nothing here is a diagnosis; the app
     * says only that this is not a symptom to log and carry on.
     */
    val sideEffectsUrgent: Set<String> = setOf(
        "severe_abdominal_pain",
        "upper_right_pain",
        "vision_change",
        // Low blood sugar is deliberately NOT here. On GLP-1 monotherapy hypoglycaemia is
        // uncommon and self-treated, so a same-day flag on it is the false alarm most users
        // meet first -- and a red triangle that cries wolf costs the triangle its meaning on
        // anaphylaxis and self-harm, which are the two symptoms in the tier above it. It keeps
        // the information circle, so it still escalates to "raise this with your prescriber".
        //
        // The cost, stated so it is not rediscovered as a bug: someone taking insulin or a
        // sulfonylurea alongside a GLP-1 does have urgent hypoglycaemia, and this under-flags
        // it for them. Conditioning the tier on a "do you also take insulin?" setting is the
        // correct fix and is deferred, not forgotten.
        "allergic_reaction",
        "cannot_keep_fluids",
        "no_bowel_movement",
        "dehydration",
        "injection_site_infection",
        "low_mood",
    )

    /**
     * The flagged symptoms where the instruction is "now", not "today".
     *
     * Anaphylaxis is the only risk in this class that is time-critical in minutes, and it is
     * labelled for all four molecules. Thoughts of self-harm are not something to raise at a next
     * appointment either. Everything in here is also in [sideEffectsUrgent]; this set only
     * changes what the escalation says.
     */
    val sideEffectsEmergency: Set<String> = setOf("allergic_reaction", "low_mood")

    /**
     * The visible side effects in the order they are seeded, with each red flag beside its anchor.
     * [keys] is the ordinary list; the result is that list with the flags woven in.
     */
    fun weaveRedFlags(keys: List<String>): List<String> {
        val out = keys.toMutableList()
        redFlagAfter.forEach { (anchor, flag) ->
            val at = out.indexOf(anchor)
            if (at >= 0) out.add(at + 1, flag) else out.add(flag)
        }
        return out
    }
}
