package app.tidemark.data

import app.tidemark.data.db.MedicationTypeEntity

/**
 * Built-in medication types, products and doses. PK values come from the cited public sources;
 * see docs/PK_MODEL.md for how each value was chosen.
 */
object Catalog {
    const val TIRZEPATIDE = "tirzepatide"
    const val SEMAGLUTIDE = "semaglutide"
    const val RETATRUTIDE = "retatrutide"
    const val LIRAGLUTIDE = "liraglutide"
    const val DULAGLUTIDE = "dulaglutide"
    const val CUSTOM = "custom"

    val types: List<MedicationTypeEntity> = listOf(
        MedicationTypeEntity(
            id = TIRZEPATIDE, name = "Tirzepatide", bioavailability = 0.80, tmaxHours = 24.0, halfLifeHours = 120.0,
            timePointsHours = "0,8,24,72,120,336,840",
            note = "Label: tmax 8–72 h, half-life ≈ 5 days, absolute bioavailability 80%.",
            publicationTitle = "FDA prescribing information, Mounjaro (tirzepatide), section 12.3; FDA Clinical Pharmacology Review NDA 215866",
            publicationUrl = "https://www.accessdata.fda.gov/drugsatfda_docs/nda/2022/215866Orig1s000ClinPharmR.pdf",
            isBuiltIn = true,
        ),
        MedicationTypeEntity(
            id = SEMAGLUTIDE, name = "Semaglutide", bioavailability = 0.89, tmaxHours = 48.0, halfLifeHours = 168.0,
            timePointsHours = "0,8,24,100,168,400,1000",
            note = "Label: maximum concentration 1–3 days after dose, half-life ≈ 1 week, bioavailability 89%.",
            publicationTitle = "FDA prescribing information, Ozempic (semaglutide), section 12.3",
            publicationUrl = "https://www.accessdata.fda.gov/drugsatfda_docs/label/2017/209637lbl.pdf",
            isBuiltIn = true,
        ),
        MedicationTypeEntity(
            id = RETATRUTIDE, name = "Retatrutide", bioavailability = 0.80, tmaxHours = 24.0, halfLifeHours = 144.0,
            timePointsHours = "0,8,24,86,144,368,920",
            note = "Not FDA approved. Half-life ≈ 6 days reported in trials; absorption and bioavailability assumed similar to tirzepatide.",
            publicationTitle = "Jastreboff AM et al. Triple-Hormone-Receptor Agonist Retatrutide for Obesity — A Phase 2 Trial. N Engl J Med 2023;389:514–526",
            publicationUrl = "https://doi.org/10.1056/NEJMoa2301972",
            isBuiltIn = true,
        ),
        MedicationTypeEntity(
            id = LIRAGLUTIDE, name = "Liraglutide", bioavailability = 0.55, tmaxHours = 11.0, halfLifeHours = 13.0,
            timePointsHours = "0,4,12,24,48,72,168",
            note = "Label: maximum concentration 8–12 h after dose, half-life ≈ 13 h, bioavailability ≈ 55%. Usually taken daily.",
            publicationTitle = "FDA prescribing information, Victoza (liraglutide), section 12.3",
            publicationUrl = "https://www.accessdata.fda.gov/drugsatfda_docs/label/2017/022341s027lbl.pdf",
            isBuiltIn = true,
        ),
        MedicationTypeEntity(
            id = DULAGLUTIDE, name = "Dulaglutide", bioavailability = 0.65, tmaxHours = 48.0, halfLifeHours = 120.0,
            timePointsHours = "0,24,72,168,336,504,840",
            note = "Label: tmax 24–72 h (median 48 h), half-life ≈ 5 days, bioavailability 65% (0.75 mg) and 47% (1.5 mg).",
            publicationTitle = "FDA prescribing information, Trulicity (dulaglutide), section 12.3",
            publicationUrl = "https://www.accessdata.fda.gov/drugsatfda_docs/label/2017/125469s007s008lbl.pdf",
            isBuiltIn = true,
        ),
        MedicationTypeEntity(
            id = CUSTOM, name = "Custom", bioavailability = 1.0, tmaxHours = 24.0, halfLifeHours = 120.0,
            timePointsHours = "0,8,24,72,120,336,840",
            note = "User-defined. Set half-life, time to peak and bioavailability to match your medication's label.",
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

    /** Site keys map to string resources in the seeder; region drives grouping and icons. */
    data class SeedSite(val key: String, val region: String, val colorHex: String?, val isUnknown: Boolean = false)

    val sites: List<SeedSite> = listOf(
        // Stomach zones run clockwise around the navel so ordered rotation moves to a neighbour.
        SeedSite("stomach_upper_left", "stomach", "#2BA59B"),
        SeedSite("stomach_upper_mid", "stomach", "#3A86D4"),
        SeedSite("stomach_upper_right", "stomach", "#5B5FD6"),
        SeedSite("stomach_mid_right", "stomach", "#8E52C9"),
        SeedSite("stomach_lower_right", "stomach", "#C2489A"),
        SeedSite("stomach_lower_mid", "stomach", "#E0604A"),
        SeedSite("stomach_lower_left", "stomach", "#D9922B"),
        SeedSite("stomach_mid_left", "stomach", "#6E9F2E"),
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
}
