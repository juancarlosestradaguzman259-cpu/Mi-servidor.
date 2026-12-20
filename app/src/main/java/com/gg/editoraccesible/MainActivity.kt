package com.gg.editoraccesible

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Editor de video muy sencillo y pensado para lectores de pantalla (TalkBack / Jieshuo).
 * Una sola pantalla, botones grandes con texto claro, y avisos hablados del progreso.
 * Todo se procesa dentro del teléfono: no usa internet ni servidores.
 */
@OptIn(UnstableApi::class)
class MainActivity : Activity() {

    private val pedirPrimero = 1
    private val pedirSegundo = 2

    private var video: Uri? = null
    private var nombre = ""
    private var duracionMs = 0L

    private var ultimo: Uri? = null
    private var ultimoTipo = "video/mp4"

    private var transformer: Transformer? = null
    private var ocupado = false
    private var ultimoAnuncio = -1
    private val holder = ProgressHolder()
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var estado: TextView
    private lateinit var infoVideo: TextView
    private lateinit var campoInicio: EditText
    private lateinit var campoFin: EditText
    private lateinit var raiz: LinearLayout

    // ---------------------------------------------------------------- interfaz

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val scroll = ScrollView(this)
        raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(40))
        }
        scroll.addView(raiz)
        setContentView(scroll)

        agregar(TextView(this).apply {
            text = "Editor de video accesible"
            textSize = 26f
            isAccessibilityHeading = true
        })

        estado = TextView(this).apply {
            text = "Bienvenido. Primero elige un video."
            textSize = 20f
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setPadding(0, dp(8), 0, dp(8))
        }
        agregar(estado)

        agregar(boton("Elegir video") { elegir(pedirPrimero) })

        infoVideo = TextView(this).apply {
            text = "Todavía no has elegido ningún video."
            textSize = 18f
        }
        agregar(infoVideo)

        agregar(encabezado("Recortar"))
        agregar(texto("Segundo donde empieza"))
        campoInicio = campo("Por ejemplo 5. Vacío para empezar desde el principio")
        agregar(campoInicio)
        agregar(texto("Segundo donde termina"))
        campoFin = campo("Por ejemplo 20. Vacío para llegar hasta el final")
        agregar(campoFin)
        agregar(boton("Recortar video") { recortar() })

        agregar(encabezado("Otras herramientas"))
        agregar(boton("Quitar el sonido del video") { quitarSonido() })
        agregar(boton("Guardar solo el audio del video") { soloAudio() })
        agregar(boton("Hacer el video más liviano") { hacerLiviano() })
        agregar(boton("Unir con otro video") { unirPrimeraParte() })

        agregar(encabezado("Resultado"))
        agregar(boton("Abrir el último resultado") { abrirResultado() })
        agregar(boton("Compartir el último resultado") { compartirResultado() })
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun agregar(v: View) {
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, dp(6), 0, dp(6)) }
        raiz.addView(v, lp)
    }

    private fun encabezado(t: String) = TextView(this).apply {
        text = t
        textSize = 22f
        isAccessibilityHeading = true
        setPadding(0, dp(16), 0, 0)
    }

    private fun texto(t: String) = TextView(this).apply {
        text = t
        textSize = 18f
    }

    private fun campo(pista: String) = EditText(this).apply {
        hint = pista
        textSize = 20f
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    }

    private fun boton(t: String, accion: () -> Unit) = Button(this).apply {
        text = t
        textSize = 20f
        isAllCaps = false
        minHeight = dp(72)
        setOnClickListener { accion() }
    }

    /** Muestra el mensaje en pantalla; el lector de pantalla lo dice en voz alta. */
    private fun decir(mensaje: String) {
        estado.text = mensaje
    }

    // ------------------------------------------------------------ elegir videos

    private fun elegir(codigo: Int) {
        if (ocupado) {
            decir("Espera, todavía estoy procesando.")
            return
        }
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }
        startActivityForResult(i, codigo)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) {
            decir("No elegiste ningún video.")
            return
        }
        when (requestCode) {
            pedirPrimero -> {
                video = uri
                nombre = nombreDe(uri)
                duracionMs = duracionDe(uri)
                val seg = duracionMs / 1000
                infoVideo.text = "Video elegido: $nombre. Dura $seg segundos."
                decir("Video elegido: $nombre. Dura $seg segundos.")
            }
            pedirSegundo -> unirSegundaParte(uri)
        }
    }

    private fun nombreDe(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0) ?: "video"
            }
        } catch (e: Exception) {
        }
        return "video"
    }

    private fun duracionDe(uri: Uri): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(this, uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            try { r.release() } catch (e: Exception) { }
        }
    }

    // ------------------------------------------------------------- herramientas

    private fun necesitaVideo(): Uri? {
        val v = video
        if (v == null) decir("Primero elige un video con el botón Elegir video.")
        return v
    }

    private fun recortar() {
        val v = necesitaVideo() ?: return
        val duracionSeg = duracionMs / 1000.0
        val ini = campoInicio.text.toString().replace(',', '.').toDoubleOrNull() ?: 0.0
        val fin = campoFin.text.toString().replace(',', '.').toDoubleOrNull() ?: duracionSeg
        val finReal = if (duracionSeg > 0) minOf(fin, duracionSeg) else fin

        if (ini < 0 || finReal <= ini) {
            decir("Los segundos no son correctos. El final debe ser mayor que el inicio.")
            return
        }
        if (duracionSeg > 0 && ini >= duracionSeg) {
            decir("El inicio es mayor que la duración del video, que es de ${duracionMs / 1000} segundos.")
            return
        }

        val recorte = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs((ini * 1000).toLong())
            .setEndPositionMs((finReal * 1000).toLong())
            .build()
        val item = MediaItem.Builder().setUri(v).setClippingConfiguration(recorte).build()
        val editado = EditedMediaItem.Builder(item).build()
        lanzar(false) { t, ruta -> t.start(editado, ruta) }
    }

    private fun quitarSonido() {
        val v = necesitaVideo() ?: return
        val editado = EditedMediaItem.Builder(MediaItem.fromUri(v)).setRemoveAudio(true).build()
        lanzar(false) { t, ruta -> t.start(editado, ruta) }
    }

    private fun soloAudio() {
        val v = necesitaVideo() ?: return
        val editado = EditedMediaItem.Builder(MediaItem.fromUri(v)).setRemoveVideo(true).build()
        lanzar(true) { t, ruta -> t.start(editado, ruta) }
    }

    private fun hacerLiviano() {
        val v = necesitaVideo() ?: return
        val efectos = Effects(emptyList(), listOf(Presentation.createForHeight(480)))
        val editado = EditedMediaItem.Builder(MediaItem.fromUri(v)).setEffects(efectos).build()
        lanzar(false) { t, ruta -> t.start(editado, ruta) }
    }

    private fun unirPrimeraParte() {
        if (necesitaVideo() == null) return
        decir("Ahora elige el segundo video. Se pondrá después del primero.")
        elegir(pedirSegundo)
    }

    private fun unirSegundaParte(segundo: Uri) {
        val primero = video ?: return
        val a = EditedMediaItem.Builder(MediaItem.fromUri(primero)).build()
        val b = EditedMediaItem.Builder(MediaItem.fromUri(segundo)).build()
        val composicion = Composition.Builder(listOf(EditedMediaItemSequence(listOf(a, b)))).build()
        lanzar(false) { t, ruta -> t.start(composicion, ruta) }
    }

    // -------------------------------------------------------------- procesamiento

    private fun lanzar(esAudio: Boolean, arrancar: (Transformer, String) -> Unit) {
        if (ocupado) {
            decir("Espera, todavía estoy procesando.")
            return
        }
        val salida = File(cacheDir, "salida_${System.currentTimeMillis()}." + if (esAudio) "m4a" else "mp4")

        val t = Transformer.Builder(this)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    terminar(salida, esAudio)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    salida.delete()
                    ocupado = false
                    decir("No se pudo procesar el video. Prueba con otro video. Detalle: ${exportException.message}")
                }
            })
            .build()

        transformer = t
        ocupado = true
        ultimoAnuncio = -1
        decir("Procesando. Esto puede tardar. No cierres la aplicación.")
        try {
            arrancar(t, salida.absolutePath)
            vigilar(t)
        } catch (e: Exception) {
            ocupado = false
            decir("No se pudo empezar a procesar: ${e.message}")
        }
    }

    /** Cada segundo revisa el avance y lo anuncia de diez en diez por ciento. */
    private fun vigilar(t: Transformer) {
        handler.postDelayed({
            if (!ocupado || transformer !== t) return@postDelayed
            if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                val p = holder.progress / 10 * 10
                if (p > 0 && p != ultimoAnuncio) {
                    ultimoAnuncio = p
                    decir("Procesando, $p por ciento.")
                }
            }
            vigilar(t)
        }, 1000)
    }

    private fun terminar(archivo: File, esAudio: Boolean) {
        decir("Terminé de procesar. Guardando el archivo.")
        Thread {
            val uri = try { guardar(archivo, esAudio) } catch (e: Exception) { null }
            archivo.delete()
            runOnUiThread {
                ocupado = false
                if (uri != null) {
                    ultimo = uri
                    ultimoTipo = if (esAudio) "audio/mp4" else "video/mp4"
                    val carpeta = if (esAudio) "Music" else "Movies"
                    decir("Listo. Se guardó en la carpeta $carpeta, dentro de EditorAccesible. " +
                        "Puedes abrirlo o compartirlo con los botones del final.")
                } else {
                    decir("El video se procesó pero no pude guardarlo en el teléfono.")
                }
            }
        }.start()
    }

    private fun guardar(archivo: File, esAudio: Boolean): Uri {
        val marca = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val valores = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "editado_$marca." + if (esAudio) "m4a" else "mp4")
            put(MediaStore.MediaColumns.MIME_TYPE, if (esAudio) "audio/mp4" else "video/mp4")
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                (if (esAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES) + "/EditorAccesible"
            )
        }
        val coleccion = if (esAudio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val uri = contentResolver.insert(coleccion, valores) ?: throw IllegalStateException("sin espacio")
        contentResolver.openOutputStream(uri)!!.use { salida ->
            archivo.inputStream().use { it.copyTo(salida) }
        }
        return uri
    }

    // ----------------------------------------------------------------- resultado

    private fun abrirResultado() {
        val u = ultimo
        if (u == null) {
            decir("Todavía no hay ningún resultado. Primero usa una herramienta.")
            return
        }
        val i = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(u, ultimoTipo)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(i)
        } catch (e: ActivityNotFoundException) {
            decir("No encontré una aplicación para abrir el resultado.")
        }
    }

    private fun compartirResultado() {
        val u = ultimo
        if (u == null) {
            decir("Todavía no hay ningún resultado. Primero usa una herramienta.")
            return
        }
        val i = Intent(Intent.ACTION_SEND).apply {
            type = ultimoTipo
            putExtra(Intent.EXTRA_STREAM, u)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(i, "Compartir resultado"))
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (isFinishing) transformer?.cancel()
        super.onDestroy()
    }
}
