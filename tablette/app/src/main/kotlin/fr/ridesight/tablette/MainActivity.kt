package fr.ridesight.tablette

import android.Manifest
import android.app.ActivityManager
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import fr.ridesight.regles.Position
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.Executors

const val AGENT = "RideSight/0.1 (prototype Android)"

class MainActivity : ComponentActivity() {
    private lateinit var guide: Guide
    private var source: SourcePosition? = null
    private val fond = Executors.newSingleThreadExecutor()
    private var derniereAdresse: Position? = null   // position de la dernière adresse obtenue
    private var demandeEnCours = false
    private var derniereDemande = 0L
    private var epinglageDemande = false

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok: Boolean ->
        if (ok) demarrerGps()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)  // écran toujours allumé
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        guide = Guide(Donnees.charger(this))
        Photos.preparer(this, guide.contenu.lieux.flatMap { it.photosAffichees })
        // Wikimedia refuse les images aux clients qui ne s'identifient pas.
        coil.Coil.setImageLoader(coil.ImageLoader.Builder(this).okHttpClient {
            okhttp3.OkHttpClient.Builder().addInterceptor { chaine ->
                chaine.proceed(chaine.request().newBuilder().header("User-Agent", AGENT).build())
            }.build()
        }.crossfade(true).build())
        setContent {
            LaunchedEffect(Unit) {
                while (true) { guide.tic(); source?.let { guide.origine = it.origine }; delay(1000) }
            }
            ThemeRideSight(jour = guide.themeJour) {
                Application(guide, surLogoLong = ::basculerSimulation)
            }
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) demarrerGps()
        else permission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    override fun onResume() {
        super.onResume()
        // Démarrage : l'app demande l'épinglage à l'écran ; le chauffeur confirme d'un toucher.
        val am = getSystemService(ActivityManager::class.java)
        if (!epinglageDemande && am.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_NONE) {
            epinglageDemande = true
            runCatching { startLockTask() }
        }
    }

    /** Tout toucher remet à zéro le compteur de retour au mode guide. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) guide.toucher()
        return super.dispatchTouchEvent(ev)
    }

    private fun demarrerGps() = utiliser(if (guide.simulation) Simulation() else Gps(this))

    private fun utiliser(s: SourcePosition) {
        source?.arreter()
        source = s
        s.demarrer { m ->
            guide.recevoir(m)
            guide.origine = s.origine
            chercherAdresse(m.position)
        }
    }

    /** Appui long sur le logo : trajet d'essai rejoué, dans la version d'essai seulement. */
    private fun basculerSimulation() {
        if (!BuildConfig.SIMULATION) return
        guide.simulation = !guide.simulation
        guide.adresse = null
        derniereAdresse = null
        if (guide.simulation) utiliser(Simulation())
        else if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) utiliser(Gps(this))
        else source?.arreter()
    }

    /**
     * « Vous êtes ici » : nom de la rue et arrondissement, recalculés tous les 100 m environ (une demande à la fois,
     * au plus toutes les 5 s). Si l'adresse n'a pas pu être recalculée et qu'on s'est éloigné de plus de 300 m,
     * elle est effacée : mieux vaut « … » qu'une commune où l'on n'est plus.
     */
    private fun chercherAdresse(p: Position) {
        val avant = derniereAdresse
        val km = if (avant != null) fr.ridesight.regles.Selection.distanceKm(avant, p) else Double.MAX_VALUE
        if (avant != null && km > 0.3) guide.adresse = null
        if (km < 0.1 || demandeEnCours || System.currentTimeMillis() - derniereDemande < 5_000) return
        if (!Geocoder.isPresent()) return
        demandeEnCours = true
        derniereDemande = System.currentTimeMillis()
        fond.execute {
            val texte = runCatching {
                @Suppress("DEPRECATION")
                Geocoder(this, Locale.FRANCE).getFromLocation(p.latitude, p.longitude, 1)?.firstOrNull()?.let { a ->
                    val cp = a.postalCode
                    val arr = if (cp != null && cp.startsWith("75") && cp.length == 5)
                        cp.takeLast(2).toIntOrNull()?.takeIf { it in 1..20 }?.let { if (it == 1) "1er" else "${it}e" } else null
                    listOfNotNull(a.thoroughfare, arr ?: a.locality).joinToString(" · ").ifEmpty { null }
                }
            }.getOrNull()
            runOnUiThread {
                demandeEnCours = false
                if (texte != null) { guide.adresse = texte; derniereAdresse = p }
            }
        }
    }

    override fun onDestroy() {
        source?.arreter()
        fond.shutdown()
        super.onDestroy()
    }
}
