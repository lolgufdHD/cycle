package fr.luteal.core.model

data class Symptom(
    val id: String,
    val category: SymptomCategory,
    val iconName: String
) {
    companion object {
        val DEFAULT_SYMPTOMS: List<Symptom> = listOf(
            Symptom("cramps", SymptomCategory.PAIN, "cramps"),
            Symptom("headache", SymptomCategory.PAIN, "headache"),
            Symptom("abdominal_pain", SymptomCategory.PAIN, "abdominal_pain"),
            Symptom("backache", SymptomCategory.PAIN, "backache"),
            Symptom("muscle_aches", SymptomCategory.PAIN, "muscle_aches"),
            Symptom("mood_changes", SymptomCategory.MOOD, "mood"),
            Symptom("anxiety", SymptomCategory.MOOD, "anxiety"),
            Symptom("fatigue", SymptomCategory.ENERGY, "fatigue"),
            Symptom("sleep_issue", SymptomCategory.ENERGY, "sleep_issue"),
            Symptom("bloating", SymptomCategory.PHYSICAL, "bloating"),
            Symptom("nausea", SymptomCategory.PHYSICAL, "nausea"),
            Symptom("digestive_changes", SymptomCategory.PHYSICAL, "digestive_changes"),
            Symptom("acne", SymptomCategory.PHYSICAL, "acne"),
            Symptom("breast_tenderness", SymptomCategory.PHYSICAL, "tenderness"),
            // A recorded illness, not a cycle symptom: worth logging because
            // it can come with pelvic pain and is often asked about at a
            // consultation. Also what Clue's "ailments: uti" imports as.
            Symptom("uti", SymptomCategory.PHYSICAL, "uti"),
            // Offered only when endometriosis is declared; see
            // [ObservationCatalog]. Safe to add client-side because the catalog
            // is client-owned under E2EE and unknown keys survive sync as
            // customs (see SymptomCatalogAdopter).
            Symptom("pelvic_pain_outside_period", SymptomCategory.PAIN, "pelvic_pain")
        )
    }
}
