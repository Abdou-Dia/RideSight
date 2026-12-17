package fr.ridesight.tablette

import android.content.Context
import fr.ridesight.regles.Contenu
import fr.ridesight.regles.Selection
import java.io.File

/**
 * Le contenu en cache. Ordre de recherche :
 *  1. Android/data/fr.ridesight.tablette/files/contenu.json, déposé à la main depuis le PC
 *     (python scripts/export_tablette.py), pour essayer le prototype avec les événements validés ;
 *  2. le contenu livré avec l'application (assets/contenu.json).
 * Plus tard, la synchronisation avec Supabase remplira le premier emplacement.
 */
object Donnees {
    fun charger(ctx: Context): Contenu {
        Selection.chargerContours(ctx.assets.open("contours.json").bufferedReader().use { it.readText() })
        val depose = ctx.getExternalFilesDir(null)?.let { File(it, "contenu.json") }
        val texte = if (depose != null && depose.isFile) depose.readText()
        else ctx.assets.open("contenu.json").bufferedReader().use { it.readText() }
        val c = Contenu.lire(texte)
        // Règle : un lieu n'est diffusé que si ses textes existent dans les cinq langues.
        return c.copy(lieux = c.lieux.filter { l -> LANGUES.all { l.textes[it] != null } })
    }
}
