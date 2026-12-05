package com.daoakashi.fluxlite.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalWindowInfo

/** Bouton / geste « retour » du système (Android) ; sur iOS, les écrans ont leurs propres boutons de fermeture. */
@Composable
expect fun RetourSysteme(actif: Boolean = true, action: () -> Unit)

/** Plein écran : barres système masquées, écran toujours allumé, paysage forcé si demandé. Rétabli en quittant. */
@Composable
expect fun ModeImmersif(paysageForce: Boolean)

/** L'écran est-il plus large que haut ? */
@Composable
fun estPaysage(): Boolean = LocalWindowInfo.current.containerSize.let { it.width > it.height }

/** Demande l'autorisation des notifications si besoin, puis appelle `apres` (accordée ou non). */
@Composable
expect fun rememberDemandeNotifications(apres: () -> Unit): () -> Unit
