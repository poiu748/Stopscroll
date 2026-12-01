package com.stopscroll.app.data

import java.security.SecureRandom

enum class AccountRole(val label: String, val description: String) {
    NORMAL_USER("Utilisateur normal", "Gérez votre propre temps d’écran."),
    PARENT("Parent", "Suivez votre temps d’écran et préparez un espace familial."),
    CHILD("Enfant", "Associez votre compte à celui de votre parent.")
}

fun generateFamilyCode(): String {
    return "%06d".format(SecureRandom().nextInt(1_000_000))
}
