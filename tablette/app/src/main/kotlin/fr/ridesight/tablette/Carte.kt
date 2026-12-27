package fr.ridesight.tablette

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.iconAnchor
import org.maplibre.android.style.layers.PropertyFactory.iconPitchAlignment
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import fr.ridesight.regles.LieuDevant
import fr.ridesight.regles.Calage
import fr.ridesight.regles.Lissage
import androidx.compose.runtime.withFrameNanos
import fr.ridesight.regles.Position
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import fr.ridesight.regles.Lieu
import org.maplibre.android.style.layers.PropertyFactory.textAnchor
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloWidth
import org.maplibre.android.style.layers.PropertyFactory.textMaxWidth
import org.maplibre.android.style.layers.PropertyFactory.textOffset
import org.maplibre.android.style.layers.PropertyFactory.textOptional
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconRotate
import org.maplibre.android.style.layers.PropertyFactory.iconRotationAlignment
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import java.io.File

/**
 * Fond de carte. De préférence le fichier de l'Île-de-France posé sur la tablette, lu sans réseau ; à défaut, la
 * même carte lue en ligne (carte du monde Protomaps du jour, morceau par morceau, gardée en cache par MapLibre).
 * La version en ligne est une solution d'essai : à terme, la tablette téléchargera le fichier depuis notre serveur.
 *
 * Fond de carte de l'Île-de-France embarqué (fichier PMTiles construit depuis OpenStreetMap avec Protomaps),
 * lu sans réseau par MapLibre. Le fichier n'est pas dans l'APK (trop lourd) : il est cherché dans
 * Android/data/fr.ridesight.tablette/files/carte/ile-de-france.pmtiles, puis dans le stockage interne.
 */
object FondDeCarte {
    const val NOM = "ile-de-france.pmtiles"
    /** Captures d'écran de test (Paparazzi) : pas de code natif MapLibre hors tablette, on dessine un fond uni. */
    var desactivee = false
    fun fichier(ctx: Context): File? = listOfNotNull(
        ctx.getExternalFilesDir(null)?.let { File(it, "carte/$NOM") },
        File(ctx.filesDir, "carte/$NOM"),
    ).firstOrNull { it.isFile && it.length() > 0 }

    /** Carte du monde publiée chaque jour ; celle d'avant-hier est sûre d'exister (gardées une semaine environ). */
    fun enLigne(): String =
        "https://build.protomaps.com/" + java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(2)
            .format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE) + ".pmtiles"

    fun adresse(ctx: Context): String = fichier(ctx)?.let { "file://${it.absolutePath}" } ?: enLigne()

    fun style(ctx: Context, sombre: Boolean, adresse: String): String =
        ctx.assets.open(if (sombre) "carte/style_nuit.json" else "carte/style_jour.json").bufferedReader().use { it.readText() }
            .replace("pmtiles://CARTE", "pmtiles://$adresse")
}

/**
 * Carte façon GPS de voiture. Le prochain lieu porte une étiquette ambre (★), les trois suivants une étiquette
 * numérotée 1, 2, 3 comme dans la liste « Ensuite devant vous ». Le passager peut déplacer et zoomer la carte :
 * elle revient sur la voiture par le bouton « Recentrer » ou seule après 20 s sans toucher.
 */
@Composable
fun Carte(position: Position?, cap: Double?, vitesseKmh: Double?, lieux: List<Lieu>, devant: List<LieuDevant>, sombre: Boolean,
          nom: (Lieu) -> String, distance: (Double) -> String, recentrer: String,
          modifier: Modifier = Modifier, surLieu: (Lieu) -> Unit = {}) {
    val fond = if (sombre) Color(0xFF1B222B) else Color(0xFFE4E0D6)
    if (LocalInspectionMode.current || FondDeCarte.desactivee) { Box(modifier.background(fond)); return }
    val ctx = LocalContext.current
    val adresse = remember { FondDeCarte.adresse(ctx) }
    var libre by remember { mutableStateOf(false) }
    var gestes by remember { mutableIntStateOf(0) }
    LaunchedEffect(gestes) { if (libre) { delay(20_000); libre = false } }
    val etiquettes = devant.take(4).mapIndexed { i, d ->
        Etiquette(d.lieu, if (i == 0) "★" else "$i", nom(d.lieu), distance(d.distanceM), i == 0)
    }
    Box(modifier.background(fond)) {
        // Changer de thème recrée la carte avec l'autre style.
        key(sombre) {
            CarteMapLibre(adresse, position, cap, vitesseKmh, lieux, devant, etiquettes, sombre, libre,
                surGeste = { libre = true; gestes++ }, modifier = Modifier.fillMaxSize(), surLieu = surLieu)
        }
        if (libre) {
            val forme = RoundedCornerShape(16.dp)
            Box(Modifier.align(Alignment.BottomStart).padding(16.dp).clip(forme)
                .background(if (sombre) Color(0xFF161B22) else Color.White)
                .border(1.dp, if (sombre) Color(0xFF2A313B) else Color(0xFFD8D2C6), forme)
                .clickable { libre = false }.padding(horizontal = 18.dp, vertical = 12.dp)) {
                Text("◎  $recentrer", color = if (sombre) Color(0xFFF3EFE6) else Color(0xFF11151A), fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Étiquette dessinée sur la carte pour un lieu de la liste. */
internal data class Etiquette(val lieu: Lieu, val numero: String, val nom: String, val distance: String, val premier: Boolean)

private class EtatCarte {
    var carte: MapLibreMap? = null
    var style: Style? = null
    var derniere: Position? = null      // dernière position reçue
    var libre = false                   // le passager a déplacé la carte : on ne la suit plus
    var libreParam = false              // dernière valeur vue du bouton Recentrer
    var retourJusqua = 0.0              // retour animé sur la voiture en cours jusqu'à cet instant (s)
    val lissage = Lissage()
    var vitesseKmh: Double? = null
    var premier: Position? = null       // prochain lieu, pour le pointillé
    var zoom: Double? = null
    var inclinaison = 0.0
    var tImage = 0.0
    var cameraAppliquee: Triple<Position, Double, Double>? = null   // position, cap, zoom
    var inclinaisonAppliquee = -1.0
    var voitureDessinee: Triple<Position, Double, Position?>? = null  // position, cap, prochain lieu
    var surLieu: (Lieu) -> Unit = {}
    var surGeste: () -> Unit = {}
    val images = HashMap<String, String>()   // nom de l'image d'étiquette → texte dessiné
}

/** Zoom selon la vitesse, comme un GPS de voiture : plus on roule vite, plus on voit loin. */
private fun zoomPour(v: Double?): Double = when {
    v == null || v < 30 -> 16.0
    v < 60 -> 15.3
    v < 90 -> 14.6
    else -> 14.0
}

@Composable
private fun CarteMapLibre(adresse: String, position: Position?, cap: Double?, vitesseKmh: Double?, lieux: List<Lieu>,
                          devant: List<LieuDevant>, etiquettes: List<Etiquette>, sombre: Boolean, libre: Boolean,
                          surGeste: () -> Unit, modifier: Modifier, surLieu: (Lieu) -> Unit) {
    val ctx = LocalContext.current
    val etat = remember { EtatCarte() }
    etat.surLieu = surLieu
    etat.surGeste = surGeste
    val parId = remember(lieux) { lieux.associateBy { it.id } }
    val vue = remember {
        MapLibre.getInstance(ctx)
        MapView(ctx).apply {
            onCreate(null)
            getMapAsync { carte ->
                carte.uiSettings.apply {
                    isLogoEnabled = false; isAttributionEnabled = false; isCompassEnabled = false
                    setAllGesturesEnabled(false)
                    isScrollGesturesEnabled = true; isZoomGesturesEnabled = true
                }
                carte.addOnCameraMoveStartedListener { raison ->
                    if (raison == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) { etat.libre = true; etat.surGeste() }
                }
                carte.cameraPosition = CameraPosition.Builder().target(LatLng(48.8566, 2.3522)).zoom(15.0).build()
                carte.setStyle(Style.Builder().fromJson(FondDeCarte.style(ctx, sombre, adresse))) { style ->
                    style.addImage("voiture", flecheVoiture())
                    // Tous les lieux publiés, avec leur nom : un appui ouvre la fiche.
                    style.addSource(GeoJsonSource("tous", FeatureCollection.fromFeatures(lieux.map { l ->
                        Feature.fromGeometry(Point.fromLngLat(l.longitude, l.latitude)).apply {
                            addStringProperty("id", l.id); addStringProperty("nom", l.nom)
                        }
                    })))
                    style.addLayer(CircleLayer("tous", "tous").withProperties(
                        circleRadius(6f), circleColor(if (sombre) "#5ED3B3" else "#0E8A6A"),
                        circleStrokeColor(if (sombre) "#0D1117" else "#FFFFFF"), circleStrokeWidth(2f)))
                    style.addLayer(SymbolLayer("tous-noms", "tous").withProperties(
                        textField(org.maplibre.android.style.expressions.Expression.get("nom")),
                        textFont(arrayOf("Noto Sans Medium")), textSize(13f), textOffset(arrayOf(0f, 1.1f)),
                        textAnchor("top"), textMaxWidth(9f),
                        textColor(if (sombre) "#E6E1D6" else "#1F2328"), textHaloColor(if (sombre) "#0D1117" else "#FFFFFF"),
                        textHaloWidth(1.6f), textOptional(true)))
                    carte.addOnMapClickListener { point ->
                        val ecran = carte.projection.toScreenLocation(point)
                        val zone = android.graphics.RectF(ecran.x - 40, ecran.y - 40, ecran.x + 40, ecran.y + 40)
                        val id = carte.queryRenderedFeatures(zone, "bulle-premier", "bulles", "lieux", "tous", "tous-noms")
                            .firstNotNullOfOrNull { it.getStringProperty("id") }
                        val lieu = id?.let { parId[it] }
                        if (lieu != null) etat.surLieu(lieu)
                        lieu != null
                    }
                    listOf("lieux", "trajet", "voiture", "bulles", "bulle-premier").forEach { style.addSource(GeoJsonSource(it)) }
                    // Lieux plus loin devant (5ᵉ à 9ᵉ) : simple point.
                    style.addLayer(CircleLayer("lieux", "lieux").withProperties(
                        circleRadius(8f), circleColor("#5ED3B3"), circleStrokeColor("#0D1117"), circleStrokeWidth(2f)))
                    // Pointillé de la voiture au prochain lieu.
                    style.addLayer(LineLayer("trajet", "trajet").withProperties(
                        lineColor("#F4B43F"), lineWidth(5f), lineOpacity(0.9f), lineDasharray(arrayOf(1f, 1.5f))))
                    style.addLayer(CircleLayer("voiture-fond", "voiture").withProperties(
                        circleRadius(16f), circleColor("#0D1117"), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f)))
                    style.addLayer(SymbolLayer("voiture", "voiture").withProperties(
                        iconImage("voiture"), iconAllowOverlap(true), iconIgnorePlacement(true),
                        iconRotationAlignment("map"), iconRotate(org.maplibre.android.style.expressions.Expression.get("cap"))))
                    // Étiquettes toujours visibles, au-dessus de tout ; les noms de la carte qu'elles recouvrent s'effacent.
                    listOf("bulles", "bulle-premier").forEach { nomCouche ->
                        style.addLayer(SymbolLayer(nomCouche, nomCouche).withProperties(
                            iconImage(org.maplibre.android.style.expressions.Expression.get("image")), iconAnchor("bottom"),
                            iconAllowOverlap(true), iconIgnorePlacement(false),
                            iconPitchAlignment("viewport"), iconRotationAlignment("viewport")))
                    }
                    etat.carte = carte
                    etat.style = style
                }
            }
        }
    }
    val cycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(cycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> vue.onStart()
                Lifecycle.Event.ON_RESUME -> vue.onResume()
                Lifecycle.Event.ON_PAUSE -> vue.onPause()
                Lifecycle.Event.ON_STOP -> vue.onStop()
                else -> {}
            }
        }
        cycle.addObserver(obs)
        if (cycle.currentState.isAtLeast(Lifecycle.State.STARTED)) vue.onStart()
        if (cycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) vue.onResume()
        onDispose { cycle.removeObserver(obs); vue.onPause(); vue.onStop(); vue.onDestroy() }
    }
    // À chaque image de l'écran : voiture, pointillé et caméra avancent en continu.
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { ns -> image(etat, vue, ns / 1e9) }
    }
    AndroidView(factory = { vue }, modifier = modifier, update = {
        val style = etat.style ?: return@AndroidView
        fun point(p: Position) = Point.fromLngLat(p.longitude, p.latitude)
        (style.getSource("lieux") as? GeoJsonSource)?.setGeoJson(
            FeatureCollection.fromFeatures(devant.drop(4).take(5).map { Feature.fromGeometry(point(it.lieu.position)).apply { addStringProperty("id", it.lieu.id) } }))
        val bulles = etiquettes.mapIndexed { i, e ->
            val image = "bulle-$i"
            val cle = "${e.numero}|${e.nom}|${e.distance}|$sombre"
            if (etat.images[image] != cle) {
                style.addImage(image, dessinerEtiquette(ctx, e, sombre))
                etat.images[image] = cle
            }
            e to Feature.fromGeometry(point(e.lieu.position)).apply { addStringProperty("id", e.lieu.id); addStringProperty("image", image) }
        }
        (style.getSource("bulles") as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(bulles.filter { !it.first.premier }.map { it.second }))
        (style.getSource("bulle-premier") as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(bulles.filter { it.first.premier }.map { it.second }))
        etat.premier = etiquettes.firstOrNull { it.premier }?.lieu?.position
        etat.vitesseKmh = vitesseKmh
        if (libre != etat.libreParam) {
            etat.libreParam = libre
            etat.libre = libre
            if (!libre) etat.retourJusqua = -1.0      // à traiter à la prochaine image
        }
        // Nouvelle position : calage sur la rue la plus proche, puis transmise au lissage.
        val carte = etat.carte
        if (position != null && position != etat.derniere) {
            etat.derniere = position
            var p: Position = position
            var c = cap
            if (carte != null) caler(carte, position, cap)?.let { r -> p = r.position; if (r.cap != null) c = r.cap }
            etat.lissage.recevoir(p, vitesseKmh, c, System.nanoTime() / 1e9)
        }
    })
}

/** Couches des rues sur lesquelles caler la voiture (ni chemins piétons, ni voies de service, ni rails). */
private val COUCHES_RUES = arrayOf(
    "roads_minor", "roads_major", "roads_highway", "roads_link",
    "roads_tunnels_minor", "roads_tunnels_major", "roads_tunnels_highway", "roads_tunnels_link",
    "roads_bridges_minor", "roads_bridges_major", "roads_bridges_highway", "roads_bridges_link",
)
private const val RAYON_CALAGE_M = 30.0

/** Rues dessinées autour de la position (lues dans le fond de carte, sans réseau), puis calage. */
private fun caler(carte: MapLibreMap, p: Position, cap: Double?): Calage.Resultat? = runCatching {
    val ecran = carte.projection.toScreenLocation(LatLng(p.latitude, p.longitude))
    val mpp = carte.projection.getMetersPerPixelAtLatitude(p.latitude).coerceAtLeast(0.05)
    val r = (RAYON_CALAGE_M / mpp).toFloat().coerceIn(20f, 200f)
    val zone = android.graphics.RectF(ecran.x - r, ecran.y - r, ecran.x + r, ecran.y + r)
    val rues = carte.queryRenderedFeatures(zone, *COUCHES_RUES).flatMap { f ->
        when (val g = f.geometry()) {
            is LineString -> listOf(g.coordinates())
            is MultiLineString -> g.coordinates()
            else -> emptyList()
        }.map { ligne -> ligne.map { Position(it.latitude(), it.longitude()) } }
    }
    Calage.caler(p, rues, cap, RAYON_CALAGE_M)
}.getOrNull()

/** Zoom de la caméra : il suit la vitesse en douceur. */
private fun versValeur(actuelle: Double, cible: Double, dt: Double, inertie: Double) =
    actuelle + (cible - actuelle) * (1 - kotlin.math.exp(-dt / inertie))

/** Une image : voiture et pointillé à leur place lissée, caméra qui suit (sauf si le passager explore la carte). */
private fun image(etat: EtatCarte, vue: MapView, t: Double) {
    val style = etat.style ?: return
    val carte = etat.carte ?: return
    val dt = (t - etat.tImage).coerceIn(0.0, 0.5)
    etat.tImage = t
    val p = etat.lissage.position(t) ?: return
    val cap = etat.lissage.cap(t)
    fun point(x: Position) = Point.fromLngLat(x.longitude, x.latitude)
    fun proches(a: Position, b: Position) = Lissage.ecart(a, b).let { (e, n) -> e * e + n * n } < 0.0025   // 5 cm
    val dessin = etat.voitureDessinee
    if (dessin == null || !proches(dessin.first, p) || kotlin.math.abs((cap ?: 0.0) - dessin.second) > 0.05 || dessin.third != etat.premier) {
        etat.voitureDessinee = Triple(p, cap ?: 0.0, etat.premier)
        (style.getSource("voiture") as? GeoJsonSource)?.setGeoJson(
            Feature.fromGeometry(point(p)).apply { addNumberProperty("cap", cap ?: 0.0) })
        (style.getSource("trajet") as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(listOfNotNull(
            etat.premier?.let { Feature.fromGeometry(LineString.fromLngLats(listOf(point(p), point(it)))) })))
    }
    if (etat.libre) return
    val zoomCible = zoomPour(etat.vitesseKmh)
    val zoom = etat.zoom?.let { versValeur(it, zoomCible, dt, 1.5) } ?: zoomCible
    etat.zoom = zoom
    etat.inclinaison = versValeur(etat.inclinaison, if (cap != null) 45.0 else 0.0, dt, 0.8)
    val cp = CameraPosition.Builder().target(LatLng(p.latitude, p.longitude)).zoom(zoom)
        .bearing(cap ?: carte.cameraPosition.bearing).tilt(etat.inclinaison)
        .padding(0.0, vue.height * 0.40, 0.0, 0.0).build()
    if (etat.retourJusqua < 0) {
        // Retour sur la voiture après exploration : un glissement, puis le suivi image par image reprend.
        carte.easeCamera(CameraUpdateFactory.newCameraPosition(cp), 800, false)
        etat.retourJusqua = t + 0.85
        etat.cameraAppliquee = null
        return
    }
    if (t < etat.retourJusqua) return
    // Voiture immobile et flèche stable : on ne redessine pas la carte pour rien.
    val avant = etat.cameraAppliquee
    if (avant != null && proches(avant.first, p) && kotlin.math.abs((cap ?: 0.0) - avant.second) < 0.05 &&
        kotlin.math.abs(zoom - avant.third) < 0.001 && kotlin.math.abs(etat.inclinaison - etat.inclinaisonAppliquee) < 0.01) return
    etat.cameraAppliquee = Triple(p, cap ?: 0.0, zoom)
    etat.inclinaisonAppliquee = etat.inclinaison
    carte.moveCamera(CameraUpdateFactory.newCameraPosition(cp))
}

/**
 * Étiquette d'un lieu : pastille (★ ou numéro), nom, distance, puis une tige et un point posé sur le lieu.
 * Dessinée à la densité de l'écran (MapLibre lit la densité du bitmap).
 */
internal fun dessinerEtiquette(ctx: Context, e: Etiquette, sombre: Boolean): Bitmap {
    val d = ctx.resources.displayMetrics.density * if (e.premier) 1.15f else 1f
    fun dp(v: Float) = v * d
    val ambre = 0xFFF4B43F.toInt(); val noir = 0xFF14181E.toInt()
    val vert = if (sombre) 0xFF5ED3B3.toInt() else 0xFF0E8A6A.toInt()
    val accent = if (e.premier) ambre else vert
    val fondPilule = if (e.premier) ambre else if (sombre) 0xFF10151C.toInt() else android.graphics.Color.WHITE
    val couleurNom = if (e.premier) noir else if (sombre) 0xFFF3EFE6.toInt() else 0xFF11151A.toInt()
    val couleurDistance = if (e.premier) noir else vert
    val fondNumero = if (e.premier) noir else vert
    val couleurNumero = if (e.premier) ambre else if (sombre) 0xFF07251D.toInt() else android.graphics.Color.WHITE

    val police = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textSize = dp(16f) }
    val nom = TextUtils.ellipsize(e.nom, police, dp(230f), TextUtils.TruncateAt.END).toString()
    val trait = dp(2f); val haut = dp(38f); val diam = dp(30f); val tige = dp(16f); val pt = dp(12f)
    val wNom = police.measureText(nom); val wDist = police.measureText(e.distance)
    val w = trait + dp(4f) + diam + dp(8f) + wNom + dp(10f) + wDist + dp(14f) + trait
    val h = trait + haut + trait + tige + pt + trait
    val b = Bitmap.createBitmap(kotlin.math.ceil(w).toInt(), kotlin.math.ceil(h).toInt(), Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    val pinceau = Paint(Paint.ANTI_ALIAS_FLAG)
    // Pilule
    val r = android.graphics.RectF(trait, trait, w - trait, trait + haut)
    pinceau.style = Paint.Style.FILL; pinceau.color = fondPilule
    c.drawRoundRect(r, haut / 2, haut / 2, pinceau)
    pinceau.style = Paint.Style.STROKE; pinceau.strokeWidth = trait; pinceau.color = accent
    c.drawRoundRect(r, haut / 2, haut / 2, pinceau)
    // Pastille numérotée
    val cx = trait + dp(4f) + diam / 2; val cy = trait + haut / 2
    pinceau.style = Paint.Style.FILL; pinceau.color = fondNumero
    c.drawCircle(cx, cy, diam / 2, pinceau)
    fun base(p: Paint) = cy - (p.ascent() + p.descent()) / 2
    police.color = couleurNumero; police.textAlign = Paint.Align.CENTER
    c.drawText(e.numero, cx, base(police), police)
    // Nom et distance
    police.textAlign = Paint.Align.LEFT
    val xNom = cx + diam / 2 + dp(8f)
    police.color = couleurNom; c.drawText(nom, xNom, base(police), police)
    police.color = couleurDistance; c.drawText(e.distance, xNom + wNom + dp(10f), base(police), police)
    // Tige et point
    pinceau.color = accent
    c.drawRect(w / 2 - dp(1.5f), trait + haut, w / 2 + dp(1.5f), trait + haut + trait + tige, pinceau)
    val py = h - trait - pt / 2
    c.drawCircle(w / 2, py, pt / 2, pinceau)
    pinceau.style = Paint.Style.STROKE; pinceau.strokeWidth = trait; pinceau.color = if (sombre) 0xFF0D1117.toInt() else android.graphics.Color.WHITE
    c.drawCircle(w / 2, py, pt / 2, pinceau)
    return b
}

/** Flèche blanche de la voiture, pointée vers le nord (tournée selon le cap). */
private fun flecheVoiture(): Bitmap {
    val t = 40
    val b = Bitmap.createBitmap(t, t, Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    val f = Path().apply { moveTo(20f, 6f); lineTo(31f, 33f); lineTo(20f, 26f); lineTo(9f, 33f); close() }
    c.drawPath(f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
    return b
}
