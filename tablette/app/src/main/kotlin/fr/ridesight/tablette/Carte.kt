package fr.ridesight.tablette

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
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

@Composable
fun Carte(position: Position?, cap: Double?, vitesseKmh: Double?, lieux: List<Lieu>, devant: List<LieuDevant>, sombre: Boolean,
          modifier: Modifier = Modifier, surLieu: (Lieu) -> Unit = {}) {
    val fond = if (sombre) Color(0xFF1B222B) else Color(0xFFE4E0D6)
    if (LocalInspectionMode.current || FondDeCarte.desactivee) { Box(modifier.background(fond)); return }
    val ctx = LocalContext.current
    val adresse = remember { FondDeCarte.adresse(ctx) }
    // Changer de thème recrée la carte avec l'autre style.
    key(sombre) { CarteMapLibre(adresse, position, cap, vitesseKmh, lieux, devant, sombre, modifier.background(fond), surLieu) }
}

private class EtatCarte {
    var carte: MapLibreMap? = null
    var style: Style? = null
    var derniere: Position? = null      // dernière position appliquée à la caméra
    var surLieu: (Lieu) -> Unit = {}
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
                          devant: List<LieuDevant>, sombre: Boolean, modifier: Modifier, surLieu: (Lieu) -> Unit) {
    val ctx = LocalContext.current
    val etat = remember { EtatCarte() }
    etat.surLieu = surLieu
    val parId = remember(lieux) { lieux.associateBy { it.id } }
    val vue = remember {
        MapLibre.getInstance(ctx)
        MapView(ctx).apply {
            onCreate(null)
            getMapAsync { carte ->
                carte.uiSettings.apply {
                    isLogoEnabled = false; isAttributionEnabled = false; isCompassEnabled = false
                    setAllGesturesEnabled(false)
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
                        circleRadius(6f), circleColor("#5ED3B3"), circleStrokeColor(if (sombre) "#0D1117" else "#FFFFFF"), circleStrokeWidth(2f)))
                    style.addLayer(SymbolLayer("tous-noms", "tous").withProperties(
                        textField(org.maplibre.android.style.expressions.Expression.get("nom")),
                        textFont(arrayOf("Noto Sans Medium")), textSize(13f), textOffset(arrayOf(0f, 1.1f)),
                        textAnchor("top"), textMaxWidth(9f),
                        textColor(if (sombre) "#E6E1D6" else "#1F2328"), textHaloColor(if (sombre) "#0D1117" else "#FFFFFF"),
                        textHaloWidth(1.6f), textOptional(true)))
                    carte.addOnMapClickListener { point ->
                        val ecran = carte.projection.toScreenLocation(point)
                        val zone = android.graphics.RectF(ecran.x - 40, ecran.y - 40, ecran.x + 40, ecran.y + 40)
                        val id = carte.queryRenderedFeatures(zone, "tous", "tous-noms", "lieux", "premier")
                            .firstNotNullOfOrNull { it.getStringProperty("id") }
                        val lieu = id?.let { parId[it] }
                        if (lieu != null) etat.surLieu(lieu)
                        lieu != null
                    }
                    style.addSource(GeoJsonSource("lieux"))
                    style.addSource(GeoJsonSource("premier"))
                    style.addSource(GeoJsonSource("voiture"))
                    style.addLayer(CircleLayer("lieux", "lieux").withProperties(
                        circleRadius(8f), circleColor("#5ED3B3"), circleStrokeColor("#0D1117"), circleStrokeWidth(2f)))
                    style.addLayer(CircleLayer("premier", "premier").withProperties(
                        circleRadius(11f), circleColor("#F4B43F"), circleStrokeColor("#0D1117"), circleStrokeWidth(2f)))
                    style.addLayer(CircleLayer("voiture-fond", "voiture").withProperties(
                        circleRadius(16f), circleColor("#0D1117"), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f)))
                    style.addLayer(SymbolLayer("voiture", "voiture").withProperties(
                        iconImage("voiture"), iconAllowOverlap(true), iconIgnorePlacement(true),
                        iconRotationAlignment("map"), iconRotate(org.maplibre.android.style.expressions.Expression.get("cap"))))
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
    AndroidView(factory = { vue }, modifier = modifier, update = {
        val style = etat.style ?: return@AndroidView
        fun point(p: Position) = Point.fromLngLat(p.longitude, p.latitude)
        (style.getSource("lieux") as? GeoJsonSource)?.setGeoJson(
            FeatureCollection.fromFeatures(devant.drop(1).take(8).map { Feature.fromGeometry(point(it.lieu.position)).apply { addStringProperty("id", it.lieu.id) } }))
        (style.getSource("premier") as? GeoJsonSource)?.setGeoJson(
            FeatureCollection.fromFeatures(devant.take(1).map { Feature.fromGeometry(point(it.lieu.position)).apply { addStringProperty("id", it.lieu.id) } }))
        (style.getSource("voiture") as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(
            listOfNotNull(position?.let { Feature.fromGeometry(point(it)).apply { addNumberProperty("cap", cap ?: 0.0) } })))
        // Caméra façon GPS de voiture : suit la voiture, orientée dans le sens de la marche, inclinée, la voiture
        // placée dans le bas de la carte pour voir ce qui arrive. Glissement d'une seconde entre deux mesures.
        val carte = etat.carte
        if (position != null && carte != null && position != etat.derniere) {
            val premiere = etat.derniere == null
            etat.derniere = position
            val h = vue.height.toDouble()
            val cp = CameraPosition.Builder().target(LatLng(position.latitude, position.longitude))
                .zoom(zoomPour(vitesseKmh)).bearing(cap ?: carte.cameraPosition.bearing).tilt(if (cap != null) 45.0 else 0.0)
                .padding(0.0, h * 0.35, 0.0, 0.0).build()
            if (premiere) carte.moveCamera(CameraUpdateFactory.newCameraPosition(cp))
            else carte.easeCamera(CameraUpdateFactory.newCameraPosition(cp), 1000, false)
        }
    })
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
