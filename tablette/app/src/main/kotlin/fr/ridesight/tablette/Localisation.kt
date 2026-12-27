package fr.ridesight.tablette

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.location.GnssStatus
import android.content.pm.PackageManager
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import fr.ridesight.regles.MoteurApproche
import fr.ridesight.regles.Mesure
import fr.ridesight.regles.Position
import java.time.Instant

/** Source de positions : le GPS de la tablette, ou un trajet rejoué (version d'essai seulement). */
interface SourcePosition {
    fun demarrer(recevoir: (Mesure) -> Unit)
    fun arreter()
    /** Version d'essai : d'où vient la dernière position (fournisseur, précision), pour le diagnostic. */
    val origine: String get() = ""
}

/**
 * Position de la tablette. Le GPS seul décroche souvent en ville (immeubles, tunnels, tablette posée loin du
 * pare-brise) : on écoute aussi le fournisseur « fusionné » d'Android (GPS + Wi-Fi + antennes, Android 12 et
 * plus) et le fournisseur réseau. Une mesure GPS récente reste prioritaire ; les autres ne servent qu'en secours,
 * et seulement si leur précision est correcte.
 */
class Gps(private val ctx: Context) : SourcePosition {
    private val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var recevoir: ((Mesure) -> Unit)? = null
    private var dernierGps = 0L     // horloge du système (ms) de la dernière mesure GPS acceptée
    private var dernierFusion = 0L
    private var derniereSource = "aucune position"
    private var satellites: String? = null     // « sat 7/19 » : utilisés / visibles
    private var precedente: Location? = null    // dernière position transmise, pour déduire vitesse et cap

    /** Ce que la tablette sait faire : sans puce GPS, seule une position approximative (Wi-Fi, antennes) existe. */
    private val pucePresente = ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS) &&
        runCatching { lm.allProviders.contains(LocationManager.GPS_PROVIDER) }.getOrDefault(false)

    override val origine: String get() = derniereSource + " · " + when {
        !pucePresente -> "PAS DE PUCE GPS"
        !runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) -> "GPS DÉSACTIVÉ"
        else -> satellites ?: "sat ?"
    }

    private val ecouteSatellites = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            val utilises = (0 until status.satelliteCount).count { status.usedInFix(it) }
            satellites = "sat $utilises/${status.satelliteCount}"
        }
    }

    /**
     * Un écouteur par fournisseur : Android ne garde qu'une inscription par écouteur, et un écouteur commun aux
     * trois fournisseurs ne recevait plus que le dernier inscrit (le réseau, lent et imprécis).
     */
    private inner class Ecoute(val fournisseur: String) : LocationListener {
        override fun onLocationChanged(l: Location) = recu(fournisseur, l)
        @Deprecated("Android < 10") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }
    private val ecoutes = mutableListOf<Ecoute>()

    @SuppressLint("MissingPermission")
    override fun demarrer(recevoir: (Mesure) -> Unit) {
        this.recevoir = recevoir
        val fournisseurs = buildList {
            add(LocationManager.GPS_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { runCatching { lm.allProviders.contains(it) }.getOrDefault(false) }
        // Dernière position connue (moins de 30 secondes) : la carte se place tout de suite.
        fournisseurs.mapNotNull { f -> runCatching { lm.getLastKnownLocation(f) }.getOrNull()?.let { f to it } }
            .filter { (_, l) -> age(l) < 30_000 }
            .maxByOrNull { (_, l) -> l.elapsedRealtimeNanos }?.let { (f, l) -> transmettre(f, l) }
        for (f in fournisseurs) {
            val e = Ecoute(f)
            // Une mesure par seconde, en demandant partout la meilleure précision (le fournisseur fusionné
            // n'allume le GPS que si on la lui demande).
            val ok = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val demande = LocationRequest.Builder(1000L).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
                        .setMinUpdateIntervalMillis(500L).build()
                    lm.requestLocationUpdates(f, demande, ctx.mainExecutor, e)
                } else lm.requestLocationUpdates(f, 1000L, 0f, e, Looper.getMainLooper())
            }.isSuccess
            if (ok) ecoutes += e
        }
        if (pucePresente) runCatching { lm.registerGnssStatusCallback(ctx.mainExecutor, ecouteSatellites) }
    }

    override fun arreter() {
        ecoutes.forEach { lm.removeUpdates(it) }; ecoutes.clear()
        runCatching { lm.unregisterGnssStatusCallback(ecouteSatellites) }
        recevoir = null
    }

    private fun age(l: Location) = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000

    private fun recu(fournisseur: String, l: Location) {
        val maintenant = System.currentTimeMillis()
        // Une position gardée en cache par Android peut dater de plusieurs minutes : on l'écarte.
        if (age(l) > 10_000) return
        when (fournisseur) {
            LocationManager.GPS_PROVIDER -> dernierGps = maintenant
            LocationManager.FUSED_PROVIDER -> {
                if (maintenant - dernierGps < 3_000) return            // le GPS répond : il prime
                if (l.hasAccuracy() && l.accuracy > SEUIL_SECOURS_M) return
                dernierFusion = maintenant
            }
            else -> {                                                  // réseau : dernier recours
                if (maintenant - dernierGps < 3_000 || maintenant - dernierFusion < 3_000) return
                if (l.hasAccuracy() && l.accuracy > SEUIL_SECOURS_M) return
            }
        }
        transmettre(fournisseur, l)
    }

    private fun transmettre(fournisseur: String, l: Location) {
        val nom = when (fournisseur) { LocationManager.GPS_PROVIDER -> "GPS"; LocationManager.NETWORK_PROVIDER -> "RÉSEAU"; else -> "FUSION" }
        derniereSource = nom + (if (l.hasAccuracy()) " ±${l.accuracy.toInt()} m" else "")
        // Cap donné par le GPS : écarté s'il est annoncé trop imprécis (à l'arrêt ou au pas, il part dans tous les sens).
        var vitesse = if (l.hasSpeed()) l.speed * 3.6 else null
        var cap = if (l.hasBearing() && !(l.hasBearingAccuracy() && l.bearingAccuracyDegrees > CAP_IMPRECIS_DEG)) l.bearing.toDouble() else null
        // Wi-Fi et antennes ne donnent ni vitesse ni cap : on les déduit du déplacement depuis la position
        // précédente, seulement si ce déplacement dépasse nettement l'imprécision des deux positions. Sinon, à
        // l'arrêt, le simple flottement de la position Wi-Fi (plusieurs dizaines de mètres) passait pour un
        // déplacement et orientait la flèche au hasard.
        val avant = precedente
        if (avant == null) precedente = l
        else if (vitesse == null || cap == null) {
            val m = avant.distanceTo(l)
            val s = (l.elapsedRealtimeNanos - avant.elapsedRealtimeNanos) / 1e9
            val flou = (if (avant.hasAccuracy()) avant.accuracy else 50f) + (if (l.hasAccuracy()) l.accuracy else 50f)
            if (m >= maxOf(40f, 1.5f * flou) && s > 0) {
                val v = m / s * 3.6
                if (v <= 200) {
                    vitesse = vitesse ?: v
                    cap = cap ?: ((avant.bearingTo(l) + 360) % 360).toDouble()
                }
                precedente = l
            } else if (s > 60) precedente = l      // trop ancienne pour mesurer un déplacement
        } else precedente = l
        recevoir?.invoke(Mesure(Position(l.latitude, l.longitude), Instant.ofEpochMilli(l.time), vitesse, cap))
    }

    private companion object {
        /** Sans GPS, on accepte une position jusqu'à 500 m près : une voiture mal placée vaut mieux qu'une voiture figée. */
        const val SEUIL_SECOURS_M = 500f
        /** Cap GPS annoncé à plus de 35° près : on ne s'y fie pas. */
        const val CAP_IMPRECIS_DEG = 35f
    }
}

/**
 * Trajet d'essai rejoué à 30 km/h : place de la Concorde, Champs-Élysées, Arc de Triomphe, avenue Kléber,
 * Trocadéro, pont d'Iéna, tour Eiffel, quais rive gauche jusqu'au Louvre et Notre-Dame. Activé par un appui
 * long sur le logo, dans la version d'essai seulement.
 */
class Simulation : SourcePosition {
    private val trajet = listOf(
        48.8656 to 2.3212, 48.8676 to 2.3134, 48.8698 to 2.3076, 48.8715 to 2.3010, 48.8731 to 2.2967,
        48.8738 to 2.2950, 48.8722 to 2.2934, 48.8686 to 2.2911, 48.8649 to 2.2882, 48.8628 to 2.2874,
        48.8611 to 2.2900, 48.8593 to 2.2925, 48.8577 to 2.2950, 48.8590 to 2.3020, 48.8614 to 2.3125,
        48.8605 to 2.3245, 48.8594 to 2.3290, 48.8580 to 2.3370, 48.8565 to 2.3430, 48.8545 to 2.3480,
        48.8530 to 2.3499,
    ).map { Position(it.first, it.second) }
    private var tache: java.util.Timer? = null

    override fun demarrer(recevoir: (Mesure) -> Unit) {
        val vitesse = 30.0 / 3.6  // m/s
        val pas = mutableListOf<Pair<Position, Double>>()
        for (i in 0 until trajet.size - 1) {
            val a = trajet[i]; val b = trajet[i + 1]
            val d = fr.ridesight.regles.Selection.distanceKm(a, b) * 1000
            val cap = MoteurApproche.relevement(a, b)
            val n = (d / vitesse).toInt().coerceAtLeast(1)
            for (k in 0 until n) {
                val f = k.toDouble() / n
                pas += Position(a.latitude + (b.latitude - a.latitude) * f, a.longitude + (b.longitude - a.longitude) * f) to cap
            }
        }
        var i = 0
        val main = android.os.Handler(Looper.getMainLooper())
        tache = java.util.Timer().apply {
            scheduleAtFixedRate(object : java.util.TimerTask() {
                override fun run() {
                    val (p, cap) = pas[i % pas.size]
                    i++
                    main.post { recevoir(Mesure(p, Instant.now(), 30.0, cap)) }
                }
            }, 0L, 1000L)
        }
    }

    override fun arreter() { tache?.cancel(); tache = null }
}
