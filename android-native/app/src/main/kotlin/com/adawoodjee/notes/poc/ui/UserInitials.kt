package com.adawoodjee.notes.poc.ui

/**
 * Port of `lib/auth/initials.ts`: derives 1–2 uppercase letters for the account avatar badge.
 * Order: fullName -> username -> email prefix -> "?".
 */
fun getInitials(
    fullName: String?,
    username: String?,
    email: String?,
): String {
    for (candidate in listOf(fullName, username)) {
        val parts = candidate.orEmpty().split(SPLIT_REGEX).filter { it.isNotEmpty() }
        if (parts.isEmpty()) continue
        val first = parts.first().first()
        val last = if (parts.size > 1) parts.last().first().toString() else ""
        return (first + last).uppercase()
    }
    val prefix = email.orEmpty().substringBefore('@').take(2).uppercase()
    return prefix.ifEmpty { "?" }
}

private val SPLIT_REGEX = Regex("[\\s_]+")
