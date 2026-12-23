package com.example.brandflow.data.repository

import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

/**
 * Stable owner-scoped workspace document identifier. The owner path provides isolation.
 * Changing governance does not create another workspace.
 */
internal fun workspaceIdentityId(name: String, industry: String, region: String): String {
    val key = listOf(name, industry, region).joinToString("") { field ->
        val normalized = Normalizer.normalize(field.trim().lowercase(Locale.ROOT), Normalizer.Form.NFC)
        "${normalized.length}:$normalized"
    }
    val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
    return "biz_" + digest.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
}
