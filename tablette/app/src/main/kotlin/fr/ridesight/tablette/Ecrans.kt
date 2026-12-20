package fr.ridesight.tablette

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import fr.ridesight.regles.Evenement
import fr.ridesight.regles.Lieu
import fr.ridesight.regles.MoteurApproche
import fr.ridesight.regles.Photo
import fr.ridesight.regles.Selection
import java.time.LocalDate

private val ARRONDI = RoundedCornerShape(28.dp)

@Composable
private fun Txt(s: String, taille: TextUnit, couleur: Color = LocalPalette.current.texte, gras: Boolean = false,
                lignes: Int = Int.MAX_VALUE, modifier: Modifier = Modifier, hauteur: TextUnit = TextUnit.Unspecified,
                espacement: TextUnit = TextUnit.Unspecified) =
    Text(s, modifier, color = couleur, fontSize = taille, fontWeight = if (gras) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = lignes, overflow = TextOverflow.Ellipsis, lineHeight = hauteur, letterSpacing = espacement)

/** Racine : choisit l'écran à afficher. Tout toucher remet à zéro le compteur de retour automatique. */
@Composable
fun Application(g: Guide, surLogoLong: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().background(p.fond)) {
        Entete(g, surLogoLong)
        Box(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            when (val e = g.ecran) {
                Ecran.Accueil -> ModeGuide(g)
                is Ecran.Alerte -> Alerte(g, e)
                is Ecran.FicheLieu -> FicheLieu(g, e.lieu)
                is Ecran.FicheEvenement -> FicheEvenement(g, e.evenement)
                Ecran.Agenda -> Agenda(g)
                Ecran.Sources -> Sources(g)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Entete(g: Guide, surLogoLong: () -> Unit) {
    val p = LocalPalette.current
    val l = g.langue
    Row(Modifier.fillMaxWidth().height(76.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        if (g.ecran == Ecran.Accueil || g.ecran is Ecran.Alerte) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(p.ambre)
                .combinedClickable(onClick = {}, onLongClick = surLogoLong), contentAlignment = Alignment.Center) {
                Txt("◉", 20.sp, p.surAmbre, gras = true)
            }
            Spacer(Modifier.width(14.dp))
            Txt("RideSight", 24.sp, gras = true)
            if (g.ecran == Ecran.Accueil) {
                Spacer(Modifier.width(20.dp))
                Box(Modifier.width(1.dp).height(40.dp).background(p.bord))
                Spacer(Modifier.width(20.dp))
                Column {
                    Txt(T.get("ici", l), 14.sp, p.doux)
                    Txt(if (g.gpsPerdu) T.get(if (g.mesure != null) "signal_faible" else "recherche", l) else g.adresse ?: "…", 19.sp, gras = true, lignes = 1)
                }
            }
        } else {
            Box(Modifier.size(48.dp).clip(CircleShape).border(1.dp, p.bord, CircleShape).clickable { g.ouvrir(Ecran.Accueil) },
                contentAlignment = Alignment.Center) { Txt("←", 24.sp) }
            Spacer(Modifier.width(18.dp))
            Txt(T.get("mode_guide", l), 20.sp, p.doux)
        }
        Spacer(Modifier.weight(1f))
        if (BuildConfig.SIMULATION && g.origine.isNotEmpty()) {
            val age = g.derniereMesure?.let { java.time.Duration.between(it, g.maintenant).seconds } ?: -1
            Txt((g.origine + if (age >= 0) " · il y a ${age} s" else "").replace(" · ", "\n"), 10.sp,
                if (g.gpsPerdu) Color(0xFFE5534B) else p.doux, gras = true, hauteur = 12.sp)
            Spacer(Modifier.width(10.dp))
        }
        if (BuildConfig.SIMULATION) {
            val etat = when (g.themeForce) { null -> "AUTO"; true -> "JOUR"; false -> "NUIT" }
            Box(Modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, p.bord, RoundedCornerShape(8.dp))
                .clickable { g.basculerTheme() }.padding(horizontal = 10.dp, vertical = 5.dp)) {
                Txt("☀/☾ $etat", 11.sp, p.doux, gras = true)
            }
            Spacer(Modifier.width(8.dp))
        }
        if (g.simulation) Pastille(T.get("simulation", l), p.ambre)
        if (g.contenu.essai) { Spacer(Modifier.width(8.dp)); Pastille(T.get("essai", l), Color(0xFFE5534B)) }
        Spacer(Modifier.width(12.dp))
        LANGUES.forEach { code ->
            val actif = code == l
            Box(Modifier.padding(start = 8.dp).size(52.dp).clip(CircleShape)
                .background(if (actif) p.ambre else Color.Transparent)
                .border(1.dp, if (actif) p.ambre else p.bord, CircleShape)
                .clickable { g.choisirLangue(code) }, contentAlignment = Alignment.Center) {
                Txt(code.uppercase(), 16.sp, if (actif) p.surAmbre else p.texte, gras = true)
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.bord))
    Spacer(Modifier.height(20.dp))
}

@Composable
private fun Pastille(s: String, c: Color) =
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(c.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 5.dp)) {
        Txt(s, 11.sp, c, gras = true, espacement = 1.sp)
    }

@Composable
private fun Cadre(modifier: Modifier = Modifier, contenu: @Composable BoxScope.() -> Unit) {
    val p = LocalPalette.current
    Box(modifier.clip(ARRONDI).background(p.carte).border(1.dp, p.bord, ARRONDI)) { contenu() }
}

@Composable
private fun Image(photo: Photo?, nom: String, modifier: Modifier) {
    val p = LocalPalette.current
    Box(modifier.background(p.carte2)) {
        if (photo != null) {
            AsyncImage(model = if (LocalInspectionMode.current) photo.url else Photos.source(photo), contentDescription = nom, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 14.dp, vertical = 6.dp)) {
                Txt(credit(photo), 11.sp, Color(0xFFE8E8E8), lignes = 1)
            }
        } else {
            Txt(nom, 18.sp, p.doux, modifier = Modifier.align(Alignment.Center).padding(24.dp))
        }
    }
}

/** Plusieurs photos : elles défilent seules (toutes les 6 s) ; un appui passe à la suivante. Crédit propre à chacune. */
@Composable
private fun Galerie(photos: List<Photo>, nom: String, modifier: Modifier) {
    if (photos.size <= 1) return Image(photos.firstOrNull(), nom, modifier)
    var i by remember(photos) { mutableIntStateOf(0) }
    LaunchedEffect(photos, i) { delay(6000); i = (i + 1) % photos.size }
    Box(modifier.clickable { i = (i + 1) % photos.size }) {
        Crossfade(targetState = i, animationSpec = tween(700), label = "photos") { k ->
            Image(photos[k], nom, Modifier.fillMaxSize())
        }
        Row(Modifier.align(Alignment.TopEnd).padding(14.dp).clip(RoundedCornerShape(99.dp))
            .background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            photos.indices.forEach { k ->
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(99.dp))
                    .background(if (k == i) Color.White else Color.White.copy(alpha = 0.4f)))
            }
        }
    }
}

private fun credit(ph: Photo): String {
    val lic = if (ph.licence.contains("Public domain", true) || ph.licence.contains("domaine public", true)) "domaine public" else ph.licence
    return "Photo : ${ph.auteur ?: "auteur inconnu"} · Wikimedia Commons · $lic"
}

// ——— Mode guide ———————————————————————————————————————————————————————————————————————————————

@Composable
private fun ModeGuide(g: Guide) {
    val p = LocalPalette.current
    val l = g.langue
    val devant = g.devant()
    val premier = devant.firstOrNull()
    val suivants = devant.drop(1).take(3)
    val bandeau = g.mesure?.position?.let { Selection.bandeau(g.evenements, it, g.heureParis) }
    Row(Modifier.fillMaxSize()) {
        // Colonne de gauche : le prochain lieu, puis les trois suivants, numérotés comme sur la carte.
        Column(Modifier.weight(0.36f).fillMaxHeight()) {
            Cadre(Modifier.weight(0.56f).fillMaxWidth().border(2.dp, if (premier != null) p.ambre else Color.Transparent, ARRONDI)
                .clickable { premier?.let { g.ouvrir(Ecran.FicheLieu(it.lieu)) } }) {
                if (premier != null) {
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(0.46f).fillMaxWidth()) {
                            Image(premier.lieu.photo, premier.lieu.nomEn(l), Modifier.fillMaxSize())
                            Box(Modifier.align(Alignment.TopEnd).padding(14.dp).clip(RoundedCornerShape(14.dp)).background(p.ambre)
                                .padding(horizontal = 14.dp, vertical = 6.dp)) {
                                Txt(T.distance(premier.distanceM, l), 26.sp, p.surAmbre, gras = true)
                            }
                        }
                        Column(Modifier.weight(0.54f).padding(horizontal = 24.dp, vertical = 18.dp)) {
                            Txt("★ " + T.get("prochain", l) + " · " + T.get("devant", l).uppercase(), 14.sp, p.ambre, gras = true, espacement = 1.5.sp, lignes = 1)
                            Spacer(Modifier.height(6.dp))
                            Txt(premier.lieu.nomEn(l), 32.sp, gras = true, lignes = 2, hauteur = 36.sp)
                            Spacer(Modifier.height(8.dp))
                            Txt(premier.lieu.texteEn(l), 17.sp, p.texte.copy(alpha = 0.85f), lignes = 4, hauteur = 24.sp)
                        }
                    }
                } else Attente(g)
            }
            Spacer(Modifier.height(16.dp))
            Cadre(Modifier.weight(0.44f).fillMaxWidth()) {
                Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 16.dp)) {
                    Txt(T.get("ensuite", l).uppercase(), 14.sp, p.vert, gras = true, espacement = 1.5.sp)
                    Spacer(Modifier.height(4.dp))
                    suivants.forEachIndexed { i, d ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(p.bord))
                        Row(Modifier.fillMaxWidth().clickable { g.ouvrir(Ecran.FicheLieu(d.lieu)) }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Numero("${i + 1}", 40.dp, 19.sp, p.vert, p.fond)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Txt(d.lieu.nomEn(l), 20.sp, gras = true, lignes = 1)
                                Txt(T.categorieLieu(d.lieu.categorie, l), 14.sp, p.doux, lignes = 1)
                            }
                            Spacer(Modifier.width(10.dp))
                            Txt(T.distance(d.distanceM, l), 19.sp, p.vert, gras = true)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Row {
                        Txt(T.get("carte_osm", l) + " · ", 12.sp, p.doux, lignes = 1, modifier = Modifier.weight(1f, fill = false))
                        Text(T.get("sources", l), color = p.doux, fontSize = 12.sp, textDecoration = TextDecoration.Underline, maxLines = 1,
                            modifier = Modifier.clickable { g.ouvrir(Ecran.Sources) })
                    }
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        // La carte prend toute la droite ; les événements s'ouvrent par-dessus depuis l'onglet du bord droit.
        Cadre(Modifier.weight(0.64f).fillMaxHeight()) {
            Carte(g.mesure?.position, g.moteur.dernierCap, g.mesure?.vitesseKmh, g.contenu.lieux, devant, p.sombre,
                nom = { it.nomEn(l) }, distance = { T.distance(it, l) }, recentrer = T.get("recentrer", l),
                modifier = Modifier.fillMaxSize()) { g.ouvrir(Ecran.FicheLieu(it)) }
            val moment = bandeau?.moment
                ?: if (g.heureParis.toLocalTime() >= Selection.HEURE_SOIR) Selection.Moment.CE_SOIR else Selection.Moment.AUJOURDHUI
            val nombre = bandeau?.parties?.sumOf { minOf(it.evenements.size, 12) } ?: 0
            Onglet(T.titrePartie(moment, Selection.Partie.A_PARIS, l), nombre, Modifier.align(Alignment.CenterEnd)) { g.ouvrirBandeau(true) }
            Panneau(g, bandeau)
        }
    }
}

/** Panneau des événements qui glisse depuis la droite par-dessus la carte ; voile sombre derrière (un appui ferme). */
@Composable
private fun BoxScope.Panneau(g: Guide, bandeau: Selection.Bandeau?) {
    val p = LocalPalette.current
    AnimatedVisibility(g.bandeauOuvert, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable { g.ouvrirBandeau(false) })
    }
    AnimatedVisibility(g.bandeauOuvert, Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        enter = slideInHorizontally { it }, exit = slideOutHorizontally { it }) {
        Row(Modifier.fillMaxHeight().width(500.dp)) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(p.ambre))
            Box(Modifier.fillMaxSize().background(p.carte)
                .clickable(remember { MutableInteractionSource() }, indication = null) {}.padding(22.dp)) {
                Bandeau(g, bandeau, Modifier.fillMaxSize()) { g.ouvrirBandeau(false) }
            }
        }
    }
}

/** Pastille ronde numérotée, la même dans la liste et sur la carte. */
@Composable
private fun Numero(s: String, taille: Dp, police: TextUnit, fond: Color, texte: Color) =
    Box(Modifier.size(taille).clip(CircleShape).background(fond), contentAlignment = Alignment.Center) {
        Txt(s, police, texte, gras = true)
    }

/** Onglet vertical collé au bord droit de la carte : titre, nombre d'événements ; un appui ouvre le panneau. */
@Composable
private fun Onglet(titre: String, nombre: Int, modifier: Modifier, ouvrir: () -> Unit) {
    val p = LocalPalette.current
    val forme = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)
    Column(modifier.clip(forme).background(p.carte).border(2.dp, p.ambre, forme).clickable(onClick = ouvrir)
        .padding(start = 14.dp, end = 12.dp, top = 18.dp, bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Txt("‹", 30.sp, p.ambre, gras = true)
        if (nombre > 0) { Spacer(Modifier.height(6.dp)); Numero("$nombre", 36.dp, 17.sp, p.ambre, p.surAmbre) }
        Spacer(Modifier.height(14.dp))
        Txt(titre, 20.sp, gras = true, lignes = 1, modifier = Modifier.vertical())
    }
}

/** Texte écrit de bas en haut. */
private fun Modifier.vertical() = this.rotate(-90f).layout { m, c ->
    val pl = m.measure(Constraints(maxWidth = if (c.hasBoundedHeight) c.maxHeight else Constraints.Infinity))
    layout(pl.height, pl.width) { pl.place(-(pl.width - pl.height) / 2, (pl.width - pl.height) / 2) }
}

@Composable
private fun Attente(g: Guide) {
    val p = LocalPalette.current
    val l = g.langue
    when (val x = g.contenuAttente()) {
        is Lieu -> Column(Modifier.fillMaxSize().clickable { g.ouvrir(Ecran.FicheLieu(x)) }) {
            Image(x.photo, x.nomEn(l), Modifier.weight(0.46f).fillMaxWidth())
            Column(Modifier.weight(0.54f).padding(horizontal = 24.dp, vertical = 18.dp)) {
                Txt("● " + T.get("a_decouvrir", l), 14.sp, p.vert, gras = true, espacement = 1.5.sp)
                Spacer(Modifier.height(6.dp))
                Txt(x.nomEn(l), 32.sp, gras = true, lignes = 2, hauteur = 36.sp)
                Spacer(Modifier.height(8.dp))
                Txt(x.texteEn(l), 17.sp, p.texte.copy(alpha = 0.85f), lignes = 4, hauteur = 24.sp)
            }
        }
        is Evenement -> Column(Modifier.fillMaxSize().clickable { g.ouvrir(Ecran.FicheEvenement(x)) }.padding(24.dp)) {
            Txt("● " + T.get("a_ne_pas_manquer", l), 14.sp, p.ambre, gras = true, espacement = 1.5.sp)
            Spacer(Modifier.height(10.dp))
            Txt(x.titre, 32.sp, gras = true, lignes = 3, hauteur = 36.sp)
            Spacer(Modifier.height(8.dp))
            Txt("${T.categorieEvenement(x.categorie, l)} · ${x.lieuNom} · ${quartier(x)}", 19.sp, couleurCategorie(x.categorie, p))
            Spacer(Modifier.height(12.dp))
            Txt(x.texteEn(l).orEmpty(), 17.sp, p.texte.copy(alpha = 0.85f), lignes = 6, hauteur = 24.sp)
        }
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Txt(T.get("recherche", l), 22.sp, p.doux) }
    }
}

private fun quartier(e: Evenement): String {
    val cp = e.codePostal
    if (e.departement == "75" && cp != null && cp.startsWith("75") && cp.length == 5) {
        val n = cp.takeLast(2).toIntOrNull() ?: return e.commune
        if (n in 1..20) return if (n == 1) "1er" else "${n}e"
    }
    return e.commune
}

@Composable
private fun Bandeau(g: Guide, b: Selection.Bandeau?, modifier: Modifier, fermer: () -> Unit) {
    val p = LocalPalette.current
    val l = g.langue
    val croix = @Composable {
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(52.dp).clip(CircleShape).background(p.carte2).clickable(onClick = fermer), contentAlignment = Alignment.Center) {
            Txt("✕", 22.sp, gras = true)
        }
    }
    Column(modifier) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (b == null || b.parties.isEmpty()) {
                item {
                    val moment = if (g.heureParis.toLocalTime() >= Selection.HEURE_SOIR) Selection.Moment.CE_SOIR else Selection.Moment.AUJOURDHUI
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Txt(T.titrePartie(moment, Selection.Partie.A_PARIS, l), 30.sp, gras = true, modifier = Modifier.weight(1f))
                        croix()
                    }
                    Spacer(Modifier.height(12.dp))
                    Txt(if (l != "fr" && g.contenu.evenements.isNotEmpty()) T.get("fr_seulement", l) else T.get("rien", l), 18.sp, p.doux)
                }
            } else b.parties.forEachIndexed { i, partie ->
                item {
                    Row(Modifier.fillMaxWidth().padding(top = if (i > 0) 10.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Txt(T.titrePartie(b.moment, partie.partie, l), if (i == 0) 30.sp else 24.sp, gras = true)
                            if (i == 0) Txt(T.jourCourt(g.heureParis.toLocalDate(), l), 16.sp, p.doux)
                        }
                        if (i == 0) croix()
                    }
                }
                items(partie.evenements.take(12), key = { "${partie.partie}-${it.evenement.cle}" }) { place ->
                    LigneEvenement(g, place.evenement, place.distanceKm)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(34.dp)).background(p.ambre)
            .clickable { g.ouvrir(Ecran.Agenda) }, contentAlignment = Alignment.Center) {
            Txt(T.get("agenda7", l) + "  →", 20.sp, p.surAmbre, gras = true, lignes = 1)
        }
    }
}

@Composable
private fun LigneEvenement(g: Guide, e: Evenement, distanceKm: Double?, jour: LocalDate? = null, surCarte: Boolean = false) {
    val p = LocalPalette.current
    val l = g.langue
    val enCours = jour == null && MoteurApproche.enCours(e, g.heureParis) &&
        (e.heureFin != null || e.dateDebut < g.heureParis.toLocalDate().toString())
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (surCarte) p.carte2 else p.carte)
        .clickable { g.ouvrir(Ecran.FicheEvenement(e)) }.padding(horizontal = 22.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(96.dp)) {
            if (enCours) Txt(T.get("en_cours", l), 14.sp, p.vert, gras = true, espacement = 1.sp, hauteur = 18.sp)
            else Txt(e.heureDebut?.take(5) ?: "—", 26.sp, gras = true)
        }
        Column(Modifier.weight(1f)) {
            Txt(e.titre, 20.sp, gras = true, lignes = 2, hauteur = 25.sp)
            Row {
                Txt(T.categorieEvenement(e.categorie, l), 16.sp, couleurCategorie(e.categorie, p))
                Txt(" · ${e.lieuNom} · ${quartier(e)}" + (distanceKm?.let { " · " + T.distance(it * 1000, l) } ?: ""),
                    16.sp, p.doux, lignes = 1)
            }
        }
    }
}

// ——— Alerte d'approche ——————————————————————————————————————————————————————————————————————————

@Composable
private fun Alerte(g: Guide, a: Ecran.Alerte) {
    val p = LocalPalette.current
    val l = g.langue
    val lieu = a.lieu
    val j = g.heureParis.toLocalDate()
    val evs = g.moteur.evenementsDuLieu(lieu, g.evenements, j, j.plusDays(1)).take(3)
    Cadre(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            Galerie(lieu.photosAffichees, lieu.nomEn(l), Modifier.weight(0.36f).fillMaxHeight())
            Column(Modifier.weight(0.64f).padding(horizontal = 36.dp, vertical = 32.dp)) {
                Txt("● " + T.get("approche", l) + " · " + T.distance(a.distanceM, l).uppercase(), 17.sp, p.ambre, gras = true, espacement = 2.sp)
                Spacer(Modifier.height(10.dp))
                Txt(lieu.nomEn(l), 52.sp, gras = true, lignes = 2, hauteur = 58.sp)
                Txt(listOfNotNull(lieu.commune, T.categorieLieu(lieu.categorie, l)).joinToString(" · "), 19.sp, p.doux)
                Spacer(Modifier.height(18.dp))
                Txt(lieu.texteEn(l), 22.sp, p.texte.copy(alpha = 0.9f), lignes = 5, hauteur = 31.sp)
                if (evs.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    Txt(T.get("ici_autour", l), 14.sp, p.doux, gras = true, espacement = 2.sp)
                    Spacer(Modifier.height(10.dp))
                    evs.forEach { LigneEvenement(g, it, null, surCarte = true); Spacer(Modifier.height(10.dp)) }
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Bouton(T.get("agenda_court", l), plein = true) { g.ouvrir(Ecran.Agenda) }
                    Spacer(Modifier.width(14.dp))
                    Bouton(T.get("fermer", l), plein = false) { g.ouvrir(Ecran.Accueil) }
                    Spacer(Modifier.weight(1f))
                    Compteur(g, "retour_dans", Guide.DUREE_ALERTE.seconds)
                }
            }
        }
    }
}

@Composable
private fun Bouton(s: String, plein: Boolean, modifier: Modifier = Modifier, action: () -> Unit) {
    val p = LocalPalette.current
    Box(modifier.height(64.dp).clip(RoundedCornerShape(32.dp)).background(if (plein) p.ambre else Color.Transparent)
        .border(1.dp, if (plein) p.ambre else p.bord, RoundedCornerShape(32.dp)).clickable(onClick = action)
        .padding(horizontal = 34.dp), contentAlignment = Alignment.Center) {
        Txt(s, 21.sp, if (plein) p.surAmbre else p.texte, gras = true)
    }
}

@Composable
private fun Compteur(g: Guide, cle: String, total: Long, largeur: Dp = 300.dp) {
    val p = LocalPalette.current
    val reste = g.resteAvantRetour() ?: return
    Column(Modifier.width(largeur), horizontalAlignment = Alignment.End) {
        Txt(String.format(T.locale(g.langue), T.get(cle, g.langue), reste), 16.sp, p.doux)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(p.carte2)) {
            Box(Modifier.fillMaxWidth((reste.toFloat() / maxOf(total, reste)).coerceIn(0f, 1f)).fillMaxHeight().background(p.ambre))
        }
    }
}

// ——— Fiches ————————————————————————————————————————————————————————————————————————————————————

@Composable
private fun FicheLieu(g: Guide, lieu: Lieu) {
    val p = LocalPalette.current
    val l = g.langue
    val j = g.heureParis.toLocalDate()
    val distance = g.mesure?.position?.let { Selection.distanceKm(it, lieu.position) * 1000 }
    val evs = g.moteur.evenementsDuLieu(lieu, g.evenements, j, j.plusDays(7))
    Row(Modifier.fillMaxSize()) {
        Cadre(Modifier.weight(0.64f).fillMaxHeight()) {
            Row(Modifier.fillMaxSize()) {
                Galerie(lieu.photosAffichees, lieu.nomEn(l), Modifier.weight(0.37f).fillMaxHeight())
                Column(Modifier.weight(0.63f).padding(32.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pastille(T.categorieLieu(lieu.categorie, l).uppercase(), p.ambre)
                        if (distance != null) { Spacer(Modifier.width(14.dp)); Txt(T.distance(distance, l), 19.sp, p.doux) }
                    }
                    Spacer(Modifier.height(14.dp))
                    Txt(lieu.nomEn(l), 48.sp, gras = true, lignes = 2, hauteur = 54.sp)
                    lieu.commune?.let { Txt(it, 19.sp, p.doux) }
                    Spacer(Modifier.height(18.dp))
                    Txt(lieu.texteEn(l), 22.sp, p.texte.copy(alpha = 0.9f), hauteur = 32.sp)
                }
            }
        }
        Spacer(Modifier.width(28.dp))
        Column(Modifier.weight(0.36f).fillMaxHeight()) {
            Txt(T.get("ici_7j", l), 30.sp, gras = true)
            Spacer(Modifier.height(14.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (evs.isEmpty()) item { Txt(T.get("rien_ici", l), 18.sp, p.doux) }
                items(evs, key = { it.cle }) { LigneEvenementJour(g, it) }
            }
            Bouton(T.get("retour_guide", l), plein = false, Modifier.fillMaxWidth()) { g.ouvrir(Ecran.Accueil) }
            Spacer(Modifier.height(12.dp))
            Compteur(g, "retour_auto", Guide.DUREE_FICHE.seconds, largeur = 10000.dp)
        }
    }
}

/** Ligne d'événement avec sa date (fiche lieu) : « en cours », « 18:30 » aujourd'hui, ou « mar. 15 ». */
@Composable
private fun LigneEvenementJour(g: Guide, e: Evenement) {
    val p = LocalPalette.current
    val l = g.langue
    val j = g.heureParis.toLocalDate()
    val debut = LocalDate.parse(e.dateDebut)
    val etiquette = when {
        MoteurApproche.enCours(e, g.heureParis) -> null
        !debut.isAfter(j) -> e.heureDebut?.take(5) ?: T.get("toute_la_journee", l)
        else -> T.jourCourt(debut, l)
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.carte)
        .clickable { g.ouvrir(Ecran.FicheEvenement(e)) }.padding(horizontal = 22.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(104.dp)) {
            if (etiquette == null) Txt(T.get("en_cours", l), 14.sp, p.vert, gras = true, hauteur = 18.sp)
            else Txt(etiquette, 21.sp, gras = true)
        }
        Column(Modifier.weight(1f)) {
            Txt(e.titre, 19.sp, gras = true, lignes = 2)
            val fin = LocalDate.parse(e.dateFin)
            Txt(if (fin.isAfter(j)) String.format(T.get("jusquau", l), T.jourCourt(fin, l)) else T.categorieEvenement(e.categorie, l),
                16.sp, p.doux, lignes = 1)
        }
    }
}

@Composable
private fun FicheEvenement(g: Guide, e: Evenement) {
    val p = LocalPalette.current
    val l = g.langue
    val debut = LocalDate.parse(e.dateDebut)
    val fin = LocalDate.parse(e.dateFin)
    val dates = if (debut == fin) T.jourLong(debut, l) else "${T.jourLong(debut, l)} → ${T.jourLong(fin, l)}"
    val heures = listOfNotNull(e.heureDebut?.take(5), e.heureFin?.take(5)).joinToString(" – ")
    Row(Modifier.fillMaxSize()) {
        Cadre(Modifier.weight(0.64f).fillMaxHeight()) {
            Column(Modifier.fillMaxSize().padding(36.dp)) {
                Pastille(T.categorieEvenement(e.categorie, l).uppercase(), couleurCategorie(e.categorie, p))
                Spacer(Modifier.height(16.dp))
                Txt(e.titre, 46.sp, gras = true, lignes = 3, hauteur = 52.sp)
                Spacer(Modifier.height(8.dp))
                Txt(listOfNotNull(e.lieuNom, e.adresse, quartier(e)).joinToString(" · "), 20.sp, p.doux, lignes = 2)
                Spacer(Modifier.height(20.dp))
                Txt(e.texteEn(l).orEmpty(), 22.sp, p.texte.copy(alpha = 0.9f), hauteur = 32.sp)
            }
        }
        Spacer(Modifier.width(28.dp))
        Column(Modifier.weight(0.36f).fillMaxHeight()) {
            Bloc(dates, heures.ifEmpty { T.get("toute_la_journee", l) })
            Spacer(Modifier.height(14.dp))
            val prix = if (e.gratuit == true) T.get("gratuit", l) else e.prixIndicatif
            if (prix != null) { Bloc(T.get("prix", l), prix); Spacer(Modifier.height(14.dp)) }
            Bloc(T.get("source", l), sourceAffichee(e), petit = true)
            Spacer(Modifier.weight(1f))
            Bouton(T.get("retour_guide", l), plein = false, Modifier.fillMaxWidth()) { g.ouvrir(Ecran.Accueil) }
            Spacer(Modifier.height(12.dp))
            Compteur(g, "retour_auto", Guide.DUREE_FICHE.seconds, largeur = 10000.dp)
        }
    }
}

/** Ligne « Source » : nom de la source et, pour les données ouvertes, sa licence (cahier des charges). */
fun sourceAffichee(e: Evenement): String = when {
    e.sourceType != "donnee_ouverte" -> e.sourceNom
    e.sourceNom.contains("Paris", true) && !e.sourceNom.contains("France", true) -> "Ville de Paris, Que faire à Paris, ODbL"
    else -> "Région Île-de-France / OpenAgenda, Licence Ouverte 2.0"
}

@Composable
private fun Bloc(titre: String, valeur: String, petit: Boolean = false) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.carte).padding(22.dp)) {
        Txt(titre, if (petit) 14.sp else 22.sp, if (petit) p.doux else p.texte, gras = true)
        Spacer(Modifier.height(6.dp))
        Txt(valeur, if (petit) 17.sp else 20.sp, if (petit) p.texte else p.doux)
    }
}

// ——— Agenda ————————————————————————————————————————————————————————————————————————————————————

@Composable
private fun Agenda(g: Guide) {
    val p = LocalPalette.current
    val l = g.langue
    var jour by remember { mutableStateOf(0) }
    var categorie by remember { mutableStateOf<String?>(null) }
    val pos = g.mesure?.position ?: fr.ridesight.regles.Position(48.8566, 2.3522)
    val pages = Selection.agenda(g.evenements, pos, g.heureParis)
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(T.get("agenda7", l), 32.sp, gras = true, modifier = Modifier.weight(1f))
            Compteur(g, "retour_auto", Guide.DUREE_FICHE.seconds)
        }
        Spacer(Modifier.height(14.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(pages.size) { i ->
                val d = pages[i].jour
                val nom = when (i) { 0 -> T.get("aujourdhui", l); 1 -> T.get("demain", l); else -> T.jourCourt(d, l) }
                Choix(nom, i == jour) { g.toucher(); jour = i }
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Choix(T.get("tous", l), categorie == null) { g.toucher(); categorie = null } }
            items(T.CATEGORIES_EVENEMENT) { c -> Choix(T.categorieEvenement(c, l), categorie == c, couleurCategorie(c, p)) { g.toucher(); categorie = c } }
        }
        Spacer(Modifier.height(16.dp))
        val b = pages[jour].blocs
        val filtre = { x: List<Selection.Place> -> x.filter { categorie == null || it.evenement.categorie == categorie } }
        val dansParis = Selection.dansParis(pos)
        val moment = if (jour == 0) Selection.Moment.AUJOURDHUI else Selection.Moment.DEMAIN
        val sections = if (dansParis) listOf(Selection.Partie.A_PARIS to filtre(b.autour + b.paris))
            else listOf(Selection.Partie.AUTOUR_DE_VOUS to filtre(b.autour), Selection.Partie.A_PARIS to filtre(b.paris))
        val toutes = (sections + (Selection.Partie.A_NE_PAS_MANQUER to filtre(b.misEnAvant))).filter { it.second.isNotEmpty() }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (toutes.isEmpty()) item {
                Txt(if (l != "fr" && g.contenu.evenements.isNotEmpty()) T.get("fr_seulement", l) else T.get("rien", l), 18.sp, p.doux)
            }
            toutes.forEach { (partie, liste) ->
                item {
                    val titre = when (partie) {
                        Selection.Partie.A_NE_PAS_MANQUER -> T.titrePartie(moment, partie, l)
                        else -> T.titrePartie(Selection.Moment.AUJOURDHUI, partie, l).substringAfter(' ').let {
                            if (partie == Selection.Partie.A_PARIS) it.replaceFirstChar(Char::uppercase) else it.replaceFirstChar(Char::uppercase)
                        }
                    }
                    Txt(titre, 22.sp, p.doux, gras = true, modifier = Modifier.padding(top = 6.dp))
                }
                items(liste, key = { "$partie-${it.evenement.cle}" }) { LigneEvenement(g, it.evenement, it.distanceKm, pages[jour].jour) }
            }
        }
    }
}

@Composable
private fun Choix(s: String, actif: Boolean, couleur: Color? = null, action: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(if (actif) p.ambre else p.carte)
        .border(1.dp, if (actif) p.ambre else p.bord, RoundedCornerShape(24.dp)).clickable(onClick = action)
        .padding(horizontal = 22.dp), contentAlignment = Alignment.Center) {
        Txt(s, 17.sp, if (actif) p.surAmbre else couleur ?: p.texte, gras = true)
    }
}

// ——— Sources et licences ————————————————————————————————————————————————————————————————————————

@Composable
private fun Sources(g: Guide) {
    val p = LocalPalette.current
    val l = g.langue
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(T.get("sources", l), 32.sp, gras = true, modifier = Modifier.weight(1f))
            Compteur(g, "retour_auto", Guide.DUREE_FICHE.seconds)
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            val blocs = listOf(
                "Événements à Paris" to "Ville de Paris, « Que faire à Paris ». Licence ODbL.",
                "Événements en Île-de-France" to "Région Île-de-France / OpenAgenda. Licence Ouverte 2.0." +
                    (g.contenu.dernierReleve?.let { " Mise à jour : $it." } ?: ""),
                "Carte et lieux" to "© contributeurs OpenStreetMap (ODbL), fond Protomaps, polices Noto (OFL). Lieux : Wikidata (CC0).",
                "Autres événements, textes et photos" to "Sites officiels des lieux et organisateurs. Textes rédigés par RideSight. " +
                    "Photos : Wikimedia Commons, auteur et licence indiqués sous chaque photo.",
            )
            blocs.forEach { (t, v) ->
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(22.dp)).background(p.carte).padding(24.dp)) {
                    Txt(t, 21.sp, gras = true)
                    Spacer(Modifier.height(10.dp))
                    Txt(v, 18.sp, p.doux, hauteur = 26.sp)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Txt(T.get("dernier_releve", l) + " : " + (g.contenu.dernierReleve ?: "—") + " · RideSight " + BuildConfig.VERSION_NAME, 17.sp, p.doux)
        Spacer(Modifier.height(6.dp))
        Txt("Les données issues de la Ville de Paris sont disponibles sous licence ODbL sur demande : contact à définir.", 17.sp, p.doux)
    }
}
