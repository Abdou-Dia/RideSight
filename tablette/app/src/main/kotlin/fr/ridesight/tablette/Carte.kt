package fr.ridesight.tablette

import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import fr.ridesight.regles.LieuDevant
import fr.ridesight.regles.Position
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

/**
 * Carte autour de la voiture (OpenStreetMap). Prototype : tuiles téléchargées puis gardées en cache par
 * osmdroid. Le fond de carte embarqué pour le hors-connexion reste à faire (poids à mesurer).
 */
@Composable
fun Carte(position: Position?, cap: Double?, devant: List<LieuDevant>, sombre: Boolean, modifier: Modifier = Modifier) {
    if (androidx.compose.ui.platform.LocalInspectionMode.current) {
        androidx.compose.foundation.layout.Box(modifier.background(if (sombre) androidx.compose.ui.graphics.Color(0xFF1B222B) else androidx.compose.ui.graphics.Color(0xFFE4E0D6)))
        return
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            Configuration.getInstance().apply {
                userAgentValue = AGENT
                osmdroidBasePath = java.io.File(ctx.filesDir, "osmdroid")
                osmdroidTileCache = java.io.File(ctx.cacheDir, "tuiles")
            }
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(false)
                zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
                isClickable = false
                controller.setZoom(15.5)
                controller.setCenter(GeoPoint(48.8566, 2.3522))  // Paris, tant que la position n'est pas connue
                overlays.add(Reperes())
            }
        },
        update = { carte ->
            (carte.overlays.firstOrNull { it is Reperes } as? Reperes)?.let { it.devant = devant; it.voiture = position; it.cap = cap }
            position?.let { carte.controller.setCenter(GeoPoint(it.latitude, it.longitude)) }
            // La nuit, la carte claire d'OpenStreetMap est assombrie (couleurs inversées, teintes conservées).
            carte.overlayManager.tilesOverlay.setColorFilter(if (sombre) NUIT_FILTRE else null)
            carte.invalidate()
        },
    )
}

private val NUIT_FILTRE = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
    -0.85f, 0f, 0f, 0f, 235f,
    0f, -0.85f, 0f, 0f, 240f,
    0f, 0f, -0.85f, 0f, 250f,
    0f, 0f, 0f, 1f, 0f,
)))

private class Reperes : Overlay() {
    var devant: List<LieuDevant> = emptyList()
    var voiture: Position? = null
    var cap: Double? = null
    private val lieu = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF5ED3B3.toInt() }
    private val premier = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF4B43F.toInt() }
    private val blanc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val noir = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0D1117.toInt() }

    override fun draw(c: Canvas, carte: MapView, ombre: Boolean) {
        if (ombre) return
        val pt = Point()
        val d = carte.resources.displayMetrics.density
        devant.take(8).forEachIndexed { i, l ->
            carte.projection.toPixels(GeoPoint(l.lieu.latitude, l.lieu.longitude), pt)
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), (if (i == 0) 11 else 8) * d, if (i == 0) premier else lieu)
        }
        voiture?.let { v ->
            carte.projection.toPixels(GeoPoint(v.latitude, v.longitude), pt)
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 16 * d, blanc)
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 13 * d, noir)
            c.save()
            c.rotate((cap ?: 0.0).toFloat(), pt.x.toFloat(), pt.y.toFloat())
            val f = Path().apply {
                moveTo(pt.x.toFloat(), pt.y - 8 * d); lineTo(pt.x + 6 * d, pt.y + 7 * d)
                lineTo(pt.x.toFloat(), pt.y + 3 * d); lineTo(pt.x - 6 * d, pt.y + 7 * d); close()
            }
            c.drawPath(f, blanc)
            c.restore()
        }
    }
}
