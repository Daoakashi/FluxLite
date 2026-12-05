package com.daoakashi.fluxlite

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Nom du système, fourni par chaque plateforme (« Android 15 », « iOS 18.2 »). */
expect val systeme: String

/** Heure actuelle en millisecondes (équivalent de System.currentTimeMillis, sur toutes les plateformes). */
expect fun maintenantMs(): Long

// --- dates et nombres en français (sans java.text, pour Android et iOS) -------------------------------------

private val JOURS = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche")
private val MOIS = listOf("janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre",
    "octobre", "novembre", "décembre")
private val MOIS_COURTS = listOf("janv.", "févr.", "mars", "avr.", "mai", "juin", "juil.", "août", "sept.", "oct.",
    "nov.", "déc.")

@OptIn(ExperimentalTime::class)
fun localDepuisMs(ms: Long): LocalDateTime =
    Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault())

private fun deux(n: Int) = n.toString().padStart(2, '0')

/** « 14:05 » */
fun heure(ms: Long): String = localDepuisMs(ms).let { "${deux(it.hour)}:${deux(it.minute)}" }

/** « mardi 3 décembre » */
fun jourLong(ms: Long): String = localDepuisMs(ms).let { "${JOURS[it.dayOfWeek.ordinal]} ${it.day} ${MOIS[it.month.ordinal]}" }

/** « 3 déc. 2026 à 14:05 » */
fun dateHeure(ms: Long): String = localDepuisMs(ms).let {
    "${it.day} ${MOIS_COURTS[it.month.ordinal]} ${it.year} à ${deux(it.hour)}:${deux(it.minute)}"
}

/** Même jour du calendrier (fuseau du téléphone). */
fun memeJour(a: Long, b: Long): Boolean = localDepuisMs(a).date == localDepuisMs(b).date

/** Nombre à virgule à la française : decimal(12.345, 1) = « 12,3 ». */
fun decimal(x: Double, chiffres: Int): String {
    if (x.isNaN() || x.isInfinite()) return "—"
    val f = 10.0.pow(chiffres)
    val r = (abs(x) * f).roundToLong()
    val entier = r / f.toLong()
    val reste = r % f.toLong()
    val signe = if (x < 0 && r != 0L) "-" else ""
    return if (chiffres == 0) "$signe$entier" else "$signe$entier,${reste.toString().padStart(chiffres, '0')}"
}

fun decimal(x: Float, chiffres: Int) = decimal(x.toDouble(), chiffres)
