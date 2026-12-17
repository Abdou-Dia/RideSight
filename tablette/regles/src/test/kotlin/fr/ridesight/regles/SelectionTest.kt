package fr.ridesight.regles

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.time.LocalDateTime
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

fun chargerContoursDuDepot() {
    val racine = File(System.getProperty("ridesight.racine") ?: "../..")
    Selection.chargerContours(File(racine, "scripts/contours.json").readText())
}

/** Compare la règle Kotlin à la règle de référence (scripts/selection.py) sur tests/vecteurs_selection.py. */
class SelectionTest {
    @BeforeTest fun contours() = chargerContoursDuDepot()

    private val donnees = Json.parseToJsonElement(
        javaClass.getResource("/vecteurs_selection.json")!!.readText()).jsonObject
    private val evenements = donnees["evenements"]!!.jsonArray.map { Contenu.json.decodeFromJsonElement(Evenement.serializer(), it) }

    private fun cles(a: JsonArray) = a.map { it.jsonPrimitive.content }

    @Test fun memesResultatsQuePython() {
        val cas = donnees["cas"]!!.jsonArray.map { it.jsonObject }
        assertEquals(40, cas.size)
        for (c in cas) {
            val nom = "${c["nom"]!!.jsonPrimitive.content} ${c["quand"]!!.jsonPrimitive.content}"
            val p = c["position"]!!.jsonArray.let { Position(it[0].jsonPrimitive.double, it[1].jsonPrimitive.double) }
            val quand = LocalDateTime.parse(c["quand"]!!.jsonPrimitive.content)
            assertEquals(c["zone"]!!.jsonPrimitive.content, Selection.zoneVoiture(p), nom)
            assertEquals(c["rayon_km"]!!.jsonPrimitive.double, Selection.rayonPour(p), nom)
            val b = Selection.bandeau(evenements, p, quand)
            assertEquals(c["moment"]!!.jsonPrimitive.content, b.moment.name, nom)
            val attendu = c["parties"]!!.jsonArray.map { it.jsonObject }
            assertEquals(attendu.map { it["partie"]!!.jsonPrimitive.content }, b.parties.map { it.partie.name }, nom)
            for ((a, k) in attendu.zip(b.parties)) {
                assertEquals(cles(a["cles"]!!.jsonArray), k.evenements.map { it.evenement.cle }, "$nom ${k.partie}")
                assertEquals(a["distances"]!!.jsonArray.map { if (it is JsonNull) null else it.jsonPrimitive.double },
                    k.evenements.map { it.distanceKm }, "$nom ${k.partie} distances")
            }
            val agenda = c["agenda"]!!.jsonArray.map { it.jsonObject }
            if (agenda.isNotEmpty()) {
                val calcule = Selection.agenda(evenements, p, quand)
                assertEquals(agenda.map { it["jour"]!!.jsonPrimitive.content }, calcule.map { it.jour.toString() }, nom)
                for ((a, j) in agenda.zip(calcule)) {
                    assertEquals(cles(a["autour"]!!.jsonArray), j.blocs.autour.map { it.evenement.cle }, "$nom ${j.jour} autour")
                    assertEquals(cles(a["paris"]!!.jsonArray), j.blocs.paris.map { it.evenement.cle }, "$nom ${j.jour} paris")
                    assertEquals(cles(a["mis_en_avant"]!!.jsonArray), j.blocs.misEnAvant.map { it.evenement.cle }, "$nom ${j.jour} avant")
                }
            }
        }
    }
}
