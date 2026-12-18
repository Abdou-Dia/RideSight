package fr.ridesight.tablette

import android.content.Context
import fr.ridesight.regles.Photo
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Photos des lieux gardées sur la tablette, pour s'afficher sans réseau. Au démarrage, les photos qui manquent
 * sont téléchargées une à une (Wikimedia limite les envois), en 960 px de large, dans files/photos/.
 * Plus tard, la source sera le stockage de RideSight (copie des photos retenues), plus Wikimedia.
 */
object Photos {
    private var dossier: File? = null
    private val fond = Executors.newSingleThreadExecutor()

    /** Wikimedia sert des vignettes à largeurs fixes : 960 px suffit pour un demi-écran de tablette. */
    fun adresse(p: Photo): String = p.url.replace("/1280px-", "/960px-")

    private fun fichier(p: Photo): File {
        val d = dossier ?: error("Photos.preparer non appelé")
        val h = MessageDigest.getInstance("SHA-1").digest(p.url.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(d, "$h.jpg")
    }

    /** Ce que l'image affiche : le fichier local s'il existe, sinon l'adresse en ligne. */
    fun source(p: Photo): Any = (if (dossier != null) fichier(p).takeIf { it.isFile } else null) ?: adresse(p)

    fun preparer(ctx: Context, photos: List<Photo>) {
        dossier = File(ctx.filesDir, "photos").apply { mkdirs() }
        val d = dossier!!
        val manquantes = photos.filter { !fichier(it).isFile }
        if (manquantes.isEmpty()) return
        fond.execute {
            for (p in manquantes) {
                runCatching {
                    val c = URL(adresse(p)).openConnection() as HttpURLConnection
                    c.setRequestProperty("User-Agent", AGENT)
                    c.connectTimeout = 15000; c.readTimeout = 30000
                    if (c.responseCode == 200) {
                        val tmp = File(d, "telechargement.tmp")
                        c.inputStream.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                        tmp.renameTo(fichier(p))
                    }
                    c.disconnect()
                }
                Thread.sleep(400)  // ménage les serveurs de Wikimedia
            }
        }
    }
}
