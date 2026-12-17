package es.iptv.reproductor

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Reproductor a pantalla completa.
 * TV: barra de información abajo (logo, programa, progreso, siguiente) y panel de canales a la izquierda.
 *   Mando: arriba (o CH+) = canal siguiente, abajo (o CH-) = anterior, OK muestra la información, izquierda abre los canales.
 *   Táctil: toca la imagen para ver la información y los botones Canales y Guía.
 * Películas y episodios: controles normales de avance y retroceso.
 */
class PlayerActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private lateinit var lista: Lista
    private lateinit var sec: String
    private lateinit var vista: PlayerView
    private lateinit var toque: View
    private lateinit var rotulo: TextView
    private lateinit var barra: View
    private lateinit var bLogo: ImageView
    private lateinit var bInicial: TextView
    private lateinit var bCanal: TextView
    private lateinit var bPrograma: TextView
    private lateinit var bHoras: View
    private lateinit var bInicio: TextView
    private lateinit var bFin: TextView
    private lateinit var bBarra: ProgressBar
    private lateinit var bSiguiente: TextView
    private lateinit var panel: View
    private lateinit var pLista: RecyclerView
    private var panelCanales: CanalAdapter? = null

    private val reloj = Handler(Looper.getMainLooper())
    private val esconderRotulo = Runnable { rotulo.visibility = View.GONE }
    private val esconderBarra = Runnable { barra.visibility = View.GONE }
    private var indice = 0
    private var posicion = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lista = Almacen.lista(this, Datos.listaId) ?: run { finish(); return }
        if (Datos.reproduccion.isEmpty()) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)
        sec = intent.getStringExtra("seccion") ?: "tv"
        indice = savedInstanceState?.getInt("indice") ?: intent.getIntExtra("indice", 0)
        posicion = savedInstanceState?.getLong("posicion") ?: 0L

        vista = findViewById(R.id.vista)
        toque = findViewById(R.id.toque)
        rotulo = findViewById(R.id.rotulo)
        barra = findViewById(R.id.barra)
        bLogo = findViewById(R.id.b_logo)
        bInicial = findViewById(R.id.b_inicial)
        bCanal = findViewById(R.id.b_canal)
        bPrograma = findViewById(R.id.b_programa)
        bHoras = findViewById(R.id.b_horas)
        bInicio = findViewById(R.id.b_inicio)
        bFin = findViewById(R.id.b_fin)
        bBarra = findViewById(R.id.b_barra)
        bSiguiente = findViewById(R.id.b_siguiente)
        panel = findViewById(R.id.panel)
        pLista = findViewById(R.id.p_lista)

        if (sec == "tv") {
            vista.useController = false
            toque.setOnClickListener { if (panel.visibility == View.VISIBLE) cerrarPanel() else alternarBarra() }
            findViewById<View>(R.id.b_botones).visibility = if (Ui.esTactil(this)) View.VISIBLE else View.GONE
            findViewById<Button>(R.id.b_canales).setOnClickListener { abrirPanel() }
            findViewById<Button>(R.id.b_guia).setOnClickListener { actualItem()?.let { Dialogos.guia(this, lista, it) } }
            val adaptador = CanalAdapter(this, lista, true, { pos -> cambiarA(pos); cerrarPanel() })
            panelCanales = adaptador
            pLista.layoutManager = LinearLayoutManager(this)
            pLista.adapter = adaptador
            pLista.itemAnimator = null
        } else {
            // Películas y episodios: controles completos (pausa, barra para avanzar, ±10 s, siguiente episodio).
            vista.useController = true
            vista.controllerAutoShow = true
            vista.controllerHideOnTouch = true
            vista.controllerShowTimeoutMs = 4000
            vista.setShowRewindButton(true)
            vista.setShowFastForwardButton(true)
            vista.setShowNextButton(sec == "episodio")
            vista.setShowPreviousButton(sec == "episodio")
            vista.isFocusable = true
            vista.isFocusableInTouchMode = true
            vista.requestFocus()
            toque.visibility = View.GONE
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    panel.visibility == View.VISIBLE -> cerrarPanel()
                    barra.visibility == View.VISIBLE && !Ui.esTactil(this@PlayerActivity) -> barra.visibility = View.GONE
                    else -> finish()
                }
            }
        })

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onStart() {
        super.onStart()
        if (::vista.isInitialized) iniciar()
    }

    override fun onStop() {
        super.onStop()
        player?.let {
            indice = it.currentMediaItemIndex
            posicion = if (sec == "tv") 0L else it.currentPosition
            it.release()
        }
        player = null
        if (::vista.isInitialized) vista.player = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("indice", player?.currentMediaItemIndex ?: indice)
        outState.putLong("posicion", if (sec == "tv") 0L else (player?.currentPosition ?: posicion))
    }

    private fun actualItem(): Item? = Datos.reproduccion.getOrNull(player?.currentMediaItemIndex ?: indice)

    private fun iniciar() {
        val elementos = Datos.reproduccion
        if (elementos.isEmpty()) { finish(); return }
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(Fuente.agente(lista))
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(30000)
        val p = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(http))
            .build()

        val items = elementos.mapIndexed { i, c ->
            val url = Fuente.url(lista, sec, c)
            val hls = url.contains(".m3u8", true) || (lista.tipo == "xtream" && sec == "tv" && lista.formato == "m3u8")
            MediaItem.Builder()
                .setUri(url)
                .setMediaId(c.id)
                .setMimeType(if (hls) MimeTypes.APPLICATION_M3U8 else null)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(if (sec == "tv") "${i + 1}  ${c.nombre}" else c.nombre).build())
                .build()
        }
        p.setMediaItems(items, indice.coerceIn(0, items.size - 1), if (posicion > 0) posicion else C.TIME_UNSET)
        p.repeatMode = if (sec == "tv") Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
        p.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                presentar(p.currentMediaItemIndex)
                if (p.playbackState == Player.STATE_IDLE) p.prepare()
            }

            override fun onPlayerError(error: PlaybackException) {
                mostrarRotulo(if (sec == "tv") "No se puede reproducir este canal" else "No se puede reproducir este vídeo", 6000)
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && sec != "tv") finish()
            }
        })
        p.prepare()
        p.playWhenReady = true
        vista.player = p
        player = p
        presentar(p.currentMediaItemIndex)
        if (sec != "tv") vista.showController()
    }

    /** Al empezar un canal: barra de información. En películas y episodios: el título arriba. */
    private fun presentar(i: Int) {
        val item = Datos.reproduccion.getOrNull(i) ?: return
        Almacen.guardarUltimo(this, lista.id, sec, item.id)
        if (sec != "tv") { mostrarRotulo(item.nombre); return }
        bCanal.text = "${i + 1}  ${item.nombre}"
        Ui.logo(bLogo, bInicial, item.logo, item.nombre)
        val ps = Guia.rapida(lista, item)
        if (ps != null) pintarGuia(ps)
        else {
            bPrograma.text = if (Guia.disponible(lista)) "Cargando programación…" else ""
            bHoras.visibility = View.INVISIBLE
            bSiguiente.text = ""
            if (Guia.disponible(lista)) Guia.hilos.execute {
                val r = Guia.de(this, lista, item)
                runOnUiThread { if (!isDestroyed && player?.currentMediaItemIndex == i) pintarGuia(r) }
            }
        }
        mostrarBarra()
    }

    private fun pintarGuia(ps: List<Programa>) {
        val a = Guia.actual(ps)
        val s = Guia.siguiente(ps)
        bPrograma.text = a?.titulo ?: if (Guia.disponible(lista)) "Sin información de programación" else ""
        bHoras.visibility = if (a != null) View.VISIBLE else View.INVISIBLE
        if (a != null) {
            bInicio.text = Guia.hora(a.inicio)
            bFin.text = Guia.hora(a.fin)
            bBarra.progress = Guia.progreso(a)
        }
        bSiguiente.text = if (s != null) "A continuación   " + Guia.hora(s.inicio) + "  ·  " + s.titulo else ""
    }

    private fun mostrarBarra() {
        barra.visibility = View.VISIBLE
        reloj.removeCallbacks(esconderBarra)
        reloj.postDelayed(esconderBarra, if (Ui.esTactil(this)) 5000 else 6000)
    }

    private fun alternarBarra() {
        if (barra.visibility == View.VISIBLE) { reloj.removeCallbacks(esconderBarra); barra.visibility = View.GONE }
        else presentar(player?.currentMediaItemIndex ?: indice)
    }

    private fun mostrarRotulo(texto: String, ms: Long = 3500) {
        rotulo.text = texto
        rotulo.visibility = View.VISIBLE
        reloj.removeCallbacks(esconderRotulo)
        reloj.postDelayed(esconderRotulo, ms)
    }

    private fun abrirPanel() {
        val ad = panelCanales ?: return
        val actual = player?.currentMediaItemIndex ?: indice
        ad.marcado = actual
        ad.mostrar(Datos.reproduccion)
        barra.visibility = View.GONE
        panel.visibility = View.VISIBLE
        pLista.scrollToPosition(actual)
        pLista.post { pLista.findViewHolderForAdapterPosition(actual)?.itemView?.requestFocus() }
    }

    private fun cerrarPanel() {
        panel.visibility = View.GONE
        toque.requestFocus()
    }

    private fun cambiarA(pos: Int) {
        val p = player ?: return
        p.seekToDefaultPosition(pos)
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        p.playWhenReady = true
    }

    private fun zapear(paso: Int) {
        val p = player ?: return
        if (paso > 0) p.seekToNextMediaItem() else p.seekToPreviousMediaItem()
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        p.playWhenReady = true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (::sec.isInitialized && sec == "tv" && event.action == KeyEvent.ACTION_DOWN && panel.visibility != View.VISIBLE) {
            when (event.keyCode) {
                // Arriba / CH+ = canal siguiente; abajo / CH- = canal anterior.
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_DPAD_UP -> { zapear(1); return true }
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_DPAD_DOWN -> { zapear(-1); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { alternarBarra(); return true }
                KeyEvent.KEYCODE_DPAD_LEFT -> { abrirPanel(); return true }
                KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_MENU -> {
                    actualItem()?.let { Dialogos.guia(this, lista, it) }; return true
                }
            }
        }
        if (::sec.isInitialized && sec != "tv" && event.action == KeyEvent.ACTION_DOWN) {
            val p = player
            val controlesVisibles = vista.isControllerFullyVisible
            if (p != null) when (event.keyCode) {
                // Mando con los controles ocultos: OK pausa/continúa, izquierda/derecha retroceden/avanzan 10 s.
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (!controlesVisibles) {
                    if (p.isPlaying) p.pause() else p.play(); vista.showController(); return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> if (!controlesVisibles) { p.seekTo(maxOf(0, p.currentPosition - 10000)); vista.showController(); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (!controlesVisibles) { p.seekTo(p.currentPosition + 10000); vista.showController(); return true }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> if (!controlesVisibles) { vista.showController(); return true }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { if (p.isPlaying) p.pause() else p.play(); vista.showController(); return true }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { p.play(); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { p.pause(); vista.showController(); return true }
                KeyEvent.KEYCODE_MEDIA_REWIND -> { p.seekTo(maxOf(0, p.currentPosition - 30000)); vista.showController(); return true }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { p.seekTo(p.currentPosition + 30000); vista.showController(); return true }
            }
            // Con los controles a la vista, el mando se mueve por ellos.
            if (vista.dispatchKeyEvent(event)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        reloj.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
