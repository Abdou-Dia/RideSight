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
fun Carte(position: Position?, cap: Double?, devant: List<LieuDevant>, sombre: Boolean, modifier: Modifier = Modifier) {
    val fond = if (sombre) Color(0xFF1B222B) else Color(0xFFE4E0D6)
    if (LocalInspectionMode.current || FondDeCarte.desactivee) { Box(modifier.background(fond)); return }
    val ctx = LocalContext.current
    val adresse = remember { FondDeCarte.adresse(ctx) }
    // Changer de thème recrée la carte avec l'autre style.
    key(sombre) { CarteMapLibre(adresse, position, cap, devant, sombre, modifier.background(fond)) }
}

private class EtatCarte { var carte: MapLibreMap? = null; var style: Style? = null }

@Composable
private fun CarteMapLibre(adresse: String, position: Position?, cap: Double?, devant: List<LieuDevant>, sombre: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    val etat = remember { EtatCarte() }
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
            FeatureCollection.fromFeatures(devant.drop(1).take(8).map { Feature.fromGeometry(point(it.lieu.position)) }))
        (style.getSource("premier") as? GeoJsonSource)?.setGeoJson(
            FeatureCollection.fromFeatures(devant.take(1).map { Feature.fromGeometry(point(it.lieu.position)) }))
        (style.getSource("voiture") as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(
            listOfNotNull(position?.let { Feature.fromGeometry(point(it)).apply { addNumberProperty("cap", cap ?: 0.0) } })))
        position?.let { etat.carte?.cameraPosition = CameraPosition.Builder().target(LatLng(it.latitude, it.longitude)).zoom(15.0).build() }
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
