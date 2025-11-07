package com.ai.talktobotar.core.lang

import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class LangDetector {

    private val client = LanguageIdentification.getClient(
        LanguageIdentificationOptions.Builder()
            .setConfidenceThreshold(0.5f) // có thể nâng lên 0.6–0.7 nếu muốn chắc hơn
            .build()
    )

    /** Trả về mã ISO như "vi", "en", "ja", hoặc null nếu không chắc. */
    suspend fun detect(text: CharSequence): String? = suspendCancellableCoroutine { cont ->
        if (text.isBlank()) {
            cont.resume(null); return@suspendCancellableCoroutine
        }
        client.identifyLanguage(text.toString())
            .addOnSuccessListener { code ->
                cont.resume(if (code == "und") null else code)
            }
            .addOnFailureListener { cont.resume(null) }
    }
}