package app.jections

import android.content.Context
import app.jections.data.SeedNames

/** Explicit key → resource map (no reflection-style lookups, so resource shrinking stays safe). */
object SeedStrings {
    private val ids: Map<String, Int> = mapOf(
        "site_stomach_upper_left" to R.string.site_stomach_upper_left,
        "site_stomach_upper_mid" to R.string.site_stomach_upper_mid,
        "site_stomach_upper_right" to R.string.site_stomach_upper_right,
        "site_stomach_mid_right" to R.string.site_stomach_mid_right,
        "site_stomach_lower_right" to R.string.site_stomach_lower_right,
        "site_stomach_lower_mid" to R.string.site_stomach_lower_mid,
        "site_stomach_lower_left" to R.string.site_stomach_lower_left,
        "site_stomach_mid_left" to R.string.site_stomach_mid_left,
        "site_arm_left" to R.string.site_arm_left,
        "site_arm_right" to R.string.site_arm_right,
        "site_thigh_left" to R.string.site_thigh_left,
        "site_thigh_right" to R.string.site_thigh_right,
        "site_hip_left" to R.string.site_hip_left,
        "site_hip_right" to R.string.site_hip_right,
        "site_unknown" to R.string.site_unknown,
        "side_effect_nausea" to R.string.side_effect_nausea,
        "side_effect_heartburn" to R.string.side_effect_heartburn,
        "side_effect_food_noise" to R.string.side_effect_food_noise,
        "side_effect_suppressed_appetite" to R.string.side_effect_suppressed_appetite,
        "side_effect_constipation" to R.string.side_effect_constipation,
        "side_effect_diarrhea" to R.string.side_effect_diarrhea,
        "side_effect_belching" to R.string.side_effect_belching,
        "side_effect_injection_site_reaction" to R.string.side_effect_injection_site_reaction,
        "side_effect_mood_swings" to R.string.side_effect_mood_swings,
        "side_effect_indigestion" to R.string.side_effect_indigestion,
        "side_effect_metallic_taste" to R.string.side_effect_metallic_taste,
        "side_effect_stomach_pain" to R.string.side_effect_stomach_pain,
        "side_effect_hair_loss" to R.string.side_effect_hair_loss,
        "side_effect_fatigue" to R.string.side_effect_fatigue,
        "side_effect_migraine" to R.string.side_effect_migraine,
        "side_effect_injection_anxiety" to R.string.side_effect_injection_anxiety,
        "side_effect_loose_skin" to R.string.side_effect_loose_skin,
        "side_effect_muscle_loss" to R.string.side_effect_muscle_loss,
        "side_effect_vomiting" to R.string.side_effect_vomiting,
        "side_effect_severe_abdominal_pain" to R.string.side_effect_severe_abdominal_pain,
        "side_effect_upper_right_pain" to R.string.side_effect_upper_right_pain,
        "side_effect_low_blood_sugar" to R.string.side_effect_low_blood_sugar,
        "side_effect_neck_lump" to R.string.side_effect_neck_lump,
        "side_effect_vision_change" to R.string.side_effect_vision_change,
        "side_effect_allergic_reaction" to R.string.side_effect_allergic_reaction,
        "side_effect_cannot_keep_fluids" to R.string.side_effect_cannot_keep_fluids,
        "side_effect_low_mood" to R.string.side_effect_low_mood,
    "side_effect_no_bowel_movement" to R.string.side_effect_no_bowel_movement,
    "side_effect_dehydration" to R.string.side_effect_dehydration,
    "side_effect_injection_site_infection" to R.string.side_effect_injection_site_infection,
        "side_effect_injection_site_lump" to R.string.side_effect_injection_site_lump,
        "side_effect_other" to R.string.side_effect_other,
    )

    fun names(context: Context) = SeedNames { kind, key ->
        ids["${kind}_$key"]?.let(context::getString) ?: key.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}
