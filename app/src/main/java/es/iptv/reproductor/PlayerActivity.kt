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
import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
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
    private var ultimoIndice = -1
    // Cambio de canal por número (teclas 0-9 del mando)
    private var numero = ""
    private val irANumero = Runnable {
        val n = numero.toIntOrNull()
        numero = ""
        if (n != null && n in 1..Datos.reproduccion.size) cambiarA(n - 1) else mostrarRotulo("No hay canal ${n ?: ""}", 2000)
    }
    // Reconexión automática: reintentos del canal actual y versiones ya probadas
    private var reintentos = 0
    private var reintentosVod = 0
    private val probadas = HashSet<String>()
    private var volviendo = false
    // Solo episodios: la serie a la que pertenecen (para "Seguir viendo").
    private var serieId = ""
    private var serieNombre = ""
    private var seriePortada = ""
    private val guardarCada = object : Runnable {
        override fun run() {
            guardarProgreso()
            reloj.postDelayed(this, 10_000)
        }
    }
    private var posicion = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        // El reproductor siempre en oscuro, aunque la app use el tema claro.
        delegate.localNightMode = androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
        super.onCreate(savedInstanceState)
        lista = Almacen.lista(this, Datos.listaId) ?: run { finish(); return }
        if (Datos.reproduccion.isEmpty()) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)
        sec = intent.getStringExtra("seccion") ?: "tv"
        indice = savedInstanceState?.getInt("indice") ?: intent.getIntExtra("indice", 0)
        posicion = savedInstanceState?.getLong("posicion") ?: 0L
        serieId = intent.getStringExtra("serie") ?: ""
        serieNombre = intent.getStringExtra("serieNombre") ?: ""
        seriePortada = intent.getStringExtra("seriePortada") ?: ""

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
        if (Ui.esTactil(this)) compactarBanner()
        (barra.parent as View).addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val ancho = maxOf((v.width * (if (Ui.esTactil(this)) 0.62f else 0.72f)).toInt(), dp(320)).coerceAtMost(v.width - dp(24))
            if (ancho > 0 && barra.layoutParams.width != ancho) barra.post { barra.layoutParams = barra.layoutParams.apply { width = ancho } }
        }
        pLista = findViewById(R.id.p_lista)

        if (sec == "tv") {
            vista.useController = false
            toque.setOnClickListener { if (panel.visibility == View.VISIBLE) cerrarPanel() else alternarBarra() }
            // Móvil: deslizar hacia arriba = canal siguiente; hacia abajo = canal anterior. Un toque, la barra.
            val gestos = android.view.GestureDetector(this, object : android.view.GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: android.view.MotionEvent) = true
                override fun onSingleTapUp(e: android.view.MotionEvent): Boolean { toque.performClick(); return true }
                override fun onFling(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, vx: Float, vy: Float): Boolean {
                    if (e1 == null || panel.visibility == View.VISIBLE) return false
                    val dy = e2.y - e1.y
                    val dx = e2.x - e1.x
                    if (Math.abs(dy) < this@PlayerActivity.dp(60) || Math.abs(dy) < Math.abs(dx) * 1.5f) return false
                    zapear(if (dy < 0) 1 else -1)
                    return true
                }
            })
            toque.setOnTouchListener { _, e -> gestos.onTouchEvent(e) }
            findViewById<View>(R.id.b_botones).visibility = if (Ui.esTactil(this)) View.VISIBLE else View.GONE
            findViewById<Button>(R.id.b_canales).setOnClickListener { abrirPanel() }
            findViewById<Button>(R.id.b_guia).apply { text = "Opciones"; setOnClickListener { opciones() } }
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
            vista.setShowSubtitleButton(true)
            // Botón "Opciones" (audio, subtítulos, imagen) que aparece junto con los controles.
            val bOpciones = findViewById<Button>(R.id.b_opciones)
            bOpciones.setOnClickListener { opciones() }
            vista.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v -> bOpciones.visibility = v })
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
        if (::vista.isInitialized) comprobarYEmpezar()
    }

    private var turno = 0
    private var aviso: androidx.appcompat.app.AlertDialog? = null

    /**
     * Antes de abrir la emisión se pregunta al servidor cuántas conexiones de la cuenta están en uso.
     * Si ya están todas (la lista se está viendo en otro aparato), no se reproduce: abrir otra haría que
     * el servidor cortara o bloqueara. Si no se puede saber (lista M3U, servidor que no lo dice), se reproduce.
     */
    private fun comprobarYEmpezar() {
        if (lista.tipo != "xtream") { iniciar(); return }
        val mio = ++turno
        mostrarRotulo("Comprobando conexiones…", 1500)
        Thread {
            var c = Fuente.conexiones(lista)
            // El servidor tarda unos segundos en dar por cerrada una conexión recién terminada (la nuestra, al
            // volver al reproductor): antes de avisar se vuelve a mirar.
            if (c != null && c.first >= c.second) { Thread.sleep(4000); c = Fuente.conexiones(lista) }
            runOnUiThread {
                if (mio != turno || isFinishing || isDestroyed || player != null) return@runOnUiThread
                if (c != null && c.first >= c.second) avisarOcupada(c.second) else iniciar()
            }
        }.start()
    }

    private fun avisarOcupada(maximo: Int) {
        aviso?.dismiss()
        val cuantas = if (maximo == 1) "1 conexión" else "$maximo conexiones"
        aviso = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("La lista se está viendo en otro aparato")
            .setMessage("Tu cuenta permite $cuantas a la vez y ya están en uso. Para la reproducción en el otro aparato, espera unos segundos y pulsa Reintentar.\n\nSi se abriera otra, el servidor podría cortar o bloquear la cuenta.")
            .setPositiveButton("Reintentar") { _, _ -> comprobarYEmpezar() }
            .setNegativeButton("Salir") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    override fun onStop() {
        super.onStop()
        turno++
        aviso?.dismiss()
        aviso = null
        reloj.removeCallbacks(guardarCada)
        guardarProgreso()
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
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(http).setLoadErrorHandlingPolicy(PausaEntreReintentos()))
            .build()

        // Audio en castellano si lo hay; el formato de imagen elegido la última vez.
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setPreferredAudioLanguages("es", "spa").build()
        vista.resizeMode = getSharedPreferences("iptv", MODE_PRIVATE).getInt("formato_imagen", AspectRatioFrameLayout.RESIZE_MODE_FIT)
        val items = elementos.mapIndexed { i, c -> elementoDe(c, i) }
        indice = indice.coerceIn(0, items.size - 1)
        // Películas y episodios: si se dejaron a medias, se sigue por donde se iba.
        var reanudado = false
        if (posicion <= 0 && sec != "tv") {
            val it0 = elementos[indice]
            val previo = if (sec == "pelis") Historial.de(this, lista.id, "pelis", it0.id)?.let { it.pos to it.dur }
            else if (serieId.isNotEmpty()) Historial.episodios(this, lista.id, serieId)[it0.id] else null
            if (previo != null && Historial.reanudable(previo.first, previo.second)) { posicion = previo.first; reanudado = true }
        }
        p.setMediaItems(items, indice, if (posicion > 0) posicion else C.TIME_UNSET)
        ultimoIndice = indice
        if (reanudado) reloj.postDelayed({ mostrarRotulo("Continuando donde lo dejaste (" + comoHora(posicion) + ")", 4000) }, 600)
        // En directo, "repetir uno": si el servidor corta la emisión, el reproductor no pasa solo al canal
        // siguiente (antes se veía La 2 un instante); se trata como un corte y se reconecta al mismo canal.
        // El cambio de canal del usuario (y la vuelta del último al primero) se hace a mano en zapear().
        p.repeatMode = if (sec == "tv") Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        p.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (sec == "tv" && reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                    p.stop()
                    reloj.post { reconectar() }
                    return
                }
                if (sec == "tv") {
                    // Un directo que el servidor corta "limpiamente" acaba como si fuera un vídeo y el reproductor
                    // saltaría al canal siguiente (La 1 -> La 2). Se vuelve al mismo canal y se trata como un corte.
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && ultimoIndice in 0 until p.mediaItemCount) {
                        p.stop()
                        volviendo = true
                        p.seekToDefaultPosition(ultimoIndice)
                        reloj.post { reconectar() }
                        return
                    }
                    // Vuelta al canal o cambio a otra versión del mismo: no es un cambio de canal del usuario.
                    if (volviendo || reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                        volviendo = false
                        presentar(p.currentMediaItemIndex)
                        return
                    }
                }
                reintentos = 0
                probadas.clear()
                intento++          // un cambio de canal del usuario anula la reconexión en curso
                reconectando = false
                // Un episodio que acaba solo y da paso al siguiente queda como visto.
                if (sec == "episodio" && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    Datos.reproduccion.getOrNull(ultimoIndice)?.let { registrar(it, 1, 1) }
                }
                ultimoIndice = p.currentMediaItemIndex
                presentar(p.currentMediaItemIndex)
                if (p.playbackState == Player.STATE_IDLE) p.prepare()
            }

            override fun onPlayerError(error: PlaybackException) {
                if (sec == "tv") reconectar()
                else if (reintentosVod < 2) {
                    reintentosVod++
                    mostrarRotulo("Reconectando…", 2500)
                    reloj.postDelayed({ player?.let { it.prepare(); it.play() } }, 1500)
                } else mostrarRotulo("No se puede reproducir este vídeo", 6000)
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) { reintentos = 0; reintentosVod = 0 }
                if (state == Player.STATE_ENDED && sec != "tv") {
                    Datos.reproduccion.getOrNull(p.currentMediaItemIndex)?.let { registrar(it, 1, 1) }
                    posicion = 0
                    finish()
                }
            }
        })
        p.prepare()
        p.playWhenReady = true
        vista.player = p
        player = p
        presentar(p.currentMediaItemIndex)
        if (sec != "tv") {
            vista.showController()
            reloj.removeCallbacks(guardarCada)
            reloj.postDelayed(guardarCada, 10_000)
        }
    }

    /** Al empezar un canal: barra de información. En películas y episodios: el título arriba. */
    private fun presentar(i: Int) {
        val item = Datos.reproduccion.getOrNull(i) ?: return
        Almacen.guardarUltimo(this, lista.id, sec, item.id)
        if (sec != "tv") { mostrarRotulo(if (sec == "pelis") Logos.titulo(item.nombre) else item.nombre); return }
        bCanal.text = "${i + 1}  ${Logos.nombre(item.nombre)}"
        Ui.logo(bLogo, bInicial, Logos.de(item), item.nombre, fondoLogo = android.graphics.Color.TRANSPARENT)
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

    /** Elemento del reproductor para un canal, película o episodio. */
    private fun elementoDe(c: Item, i: Int): MediaItem {
        val url = Fuente.url(lista, sec, c)
        val hls = url.contains(".m3u8", true) || (lista.tipo == "xtream" && sec == "tv" && lista.formato == "m3u8")
        return MediaItem.Builder()
            .setUri(url)
            .setMediaId(c.id)
            .setMimeType(if (hls) MimeTypes.APPLICATION_M3U8 else null)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(if (sec == "tv") "${i + 1}  ${c.nombre}" else c.nombre).build())
            .build()
    }

    /** Teclas numéricas: se juntan las cifras y, tras un momento sin pulsar, se va a ese canal. */
    private fun teclear(cifra: Int) {
        if (numero.length >= 4) numero = ""
        numero += cifra
        mostrarRotulo("Canal  $numero _", 2500)
        reloj.removeCallbacks(irANumero)
        reloj.postDelayed(irANumero, 1500)
    }

    /** En el móvil, el banner con tamaños de móvil (los del diseño son para verlo de lejos en la tele). */
    private fun compactarBanner() {
        barra.setPadding(dp(16), dp(12), dp(16), dp(12))
        (barra.layoutParams as android.widget.FrameLayout.LayoutParams).setMargins(dp(12), dp(12), dp(12), dp(12))
        findViewById<View>(R.id.b_logo_caja).layoutParams.apply { width = dp(76); height = dp(46) }
        bCanal.textSize = 16f
        bPrograma.textSize = 14f
        bInicio.textSize = 12f
        bFin.textSize = 12f
        bSiguiente.textSize = 12f
        ((bCanal.parent as View).parent as View).let { (it.layoutParams as android.widget.LinearLayout.LayoutParams).marginStart = dp(12) }
        listOf(R.id.b_canales, R.id.b_guia).forEach { id ->
            findViewById<Button>(id).apply {
                textSize = 13f
                minHeight = dp(34); minimumHeight = dp(34)
                setPadding(dp(12), 0, dp(12), 0)
            }
        }
    }

    private var reconectando = false
    private var intento = 0

    /**
     * El canal ha fallado: se cierra la conexión, se espera a que el servidor la dé por terminada y se reintenta
     * dos veces; si sigue sin ir, se pasa a otra versión del MISMO canal (otra calidad), aunque esté oculta.
     * Esperar es importante: si se abre otra conexión mientras el servidor aún cuenta la anterior, lo ve como
     * dos conexiones a la vez y puede bloquear la cuenta.
     */
    private fun reconectar() {
        val p = player ?: return
        if (reconectando) return
        val i = p.currentMediaItemIndex
        val item = Datos.reproduccion.getOrNull(i) ?: return
        probadas.add(item.id)
        p.stop()
        reconectando = true
        val mio = ++intento
        val cambiar = reintentos >= 2
        if (!cambiar) reintentos++
        mostrarRotulo(if (cambiar) "Buscando otra calidad del canal…" else "Reconectando…", 8000)
        val canales = Datos.items("tv")
        val l = lista
        Thread {
            var alt: Item? = null
            if (cambiar) {
                // Solo versiones del mismo canal (mismo dial de Movistar), de más a menos estable. Si no está en
                // los diales, las que tienen exactamente el mismo nombre limpio ("la 1" HD / FHD / SD...).
                val grupo = Orden.candidatas(canales).firstOrNull { g -> g.any { it.id == item.id } }
                    ?: Orden.limpiar(item.nombre).let { n -> if (n.isEmpty()) emptyList() else canales.filter { Orden.limpiar(it.nombre) == n }.sortedBy { Orden.rango(it.nombre) } }
                alt = grupo.firstOrNull { it.id !in probadas && it.id != item.id }
            }
            if (!cambiar || alt != null) esperarConexionLibre(l)
            runOnUiThread {
                if (mio != intento) return@runOnUiThread
                reconectando = false
                val pp = player ?: return@runOnUiThread
                if (isDestroyed || pp.currentMediaItemIndex != i) return@runOnUiThread
                if (!cambiar) {
                    pp.seekToDefaultPosition(i); pp.prepare(); pp.play()
                    return@runOnUiThread
                }
                val a = alt
                if (a == null) { mostrarRotulo("Este canal no emite ahora mismo", 5000); return@runOnUiThread }
                probadas.add(a.id)
                reintentos = 0
                mostrarRotulo("Cambiando a otra calidad: " + a.nombre, 4000)
                pp.replaceMediaItem(i, elementoDe(a, i))
                pp.seekToDefaultPosition(i)
                pp.prepare()
                pp.play()
            }
        }.start()
    }

    /** Espera (en segundo plano) a que el servidor libere la conexión anterior: unos segundos y, con Xtream, hasta ver una libre. */
    private fun esperarConexionLibre(l: Lista) {
        Thread.sleep(3000)
        if (l.tipo != "xtream") return
        repeat(8) {
            val c = Fuente.conexiones(l) ?: return
            if (c.first < c.second) return
            Thread.sleep(3000)
        }
    }

    /** Opciones del reproductor: programación (TV), audio, subtítulos y formato de imagen. */
    private fun opciones() {
        val p = player ?: return
        val acciones = mutableListOf<Pair<String, () -> Unit>>()
        if (sec == "tv") actualItem()?.let { c -> acciones.add("Programación del canal" to { Dialogos.guia(this, lista, c) }) }
        val grupos = p.currentTracks.groups
        var n = 0
        grupos.filter { it.type == C.TRACK_TYPE_AUDIO }.forEach { g ->
            for (k in 0 until g.length) {
                if (!g.isTrackSupported(k)) continue
                n++
                val f = g.getTrackFormat(k)
                val marca = if (g.isTrackSelected(k)) "✓  " else ""
                acciones.add(marca + "Audio: " + nombrePista(f, n) to {
                    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                        .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, k)).build()
                })
            }
        }
        val textos = grupos.filter { it.type == C.TRACK_TYPE_TEXT }
        if (textos.isNotEmpty()) {
            val sinSubs = p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) || textos.none { it.isSelected }
            acciones.add((if (sinSubs) "✓  " else "") + "Subtítulos: desactivados" to {
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            })
            var t = 0
            textos.forEach { g ->
                for (k in 0 until g.length) {
                    if (!g.isTrackSupported(k)) continue
                    t++
                    val f = g.getTrackFormat(k)
                    val marca = if (!sinSubs && g.isTrackSelected(k)) "✓  " else ""
                    acciones.add(marca + "Subtítulos: " + nombrePista(f, t) to {
                        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, k)).build()
                    })
                }
            }
        }
        listOf(
            "Ajustar a la pantalla" to AspectRatioFrameLayout.RESIZE_MODE_FIT,
            "Rellenar (zoom, sin bandas negras)" to AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            "Estirar" to AspectRatioFrameLayout.RESIZE_MODE_FILL,
        ).forEach { (nombre, modo) ->
            acciones.add((if (vista.resizeMode == modo) "✓  " else "") + "Imagen: " + nombre to {
                vista.resizeMode = modo
                getSharedPreferences("iptv", MODE_PRIVATE).edit().putInt("formato_imagen", modo).apply()
            })
        }
        Dialogos.menu(this, "Opciones", acciones.map { it.first }) { i -> acciones[i].second() }
    }

    /** "Español · 5.1", "Inglés", o "Pista 2" si no trae datos. */
    private fun nombrePista(f: Format, n: Int): String {
        val es = java.util.Locale("es", "ES")
        val idioma = f.language?.takeIf { it.isNotBlank() && it != "und" }?.let { l ->
            java.util.Locale(l).getDisplayLanguage(es).replaceFirstChar { it.uppercase() }
        }
        val partes = listOfNotNull(idioma, f.label?.takeIf { it.isNotBlank() }, if (f.channelCount >= 6) "5.1" else null).distinct()
        return if (partes.isEmpty()) "Pista $n" else partes.joinToString("  ·  ")
    }

    private fun comoHora(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** Guarda por dónde va la película o el episodio actual. */
    private fun guardarProgreso() {
        if (!::sec.isInitialized || sec == "tv") return
        val p = player ?: return
        val item = Datos.reproduccion.getOrNull(p.currentMediaItemIndex) ?: return
        val pos = p.currentPosition
        if (pos < 5_000) return
        registrar(item, pos, if (p.duration > 0) p.duration else 0L)
    }

    private fun registrar(item: Item, pos: Long, dur: Long) {
        if (sec == "pelis") {
            if (Historial.terminado(pos, dur)) Historial.quitar(this, lista.id, "pelis", item.id)
            else Historial.guardar(this, lista.id, Visto("pelis", item.id, item.nombre, item.logo, pos = pos, dur = dur))
        } else if (sec == "episodio" && serieId.isNotEmpty()) {
            Historial.guardarEpisodio(this, lista.id, serieId, item.id, pos, dur)
            if (Historial.terminado(pos, dur)) {
                val siguiente = Datos.reproduccion.getOrNull(Datos.reproduccion.indexOf(item) + 1)
                if (siguiente != null) Historial.guardar(this, lista.id, Visto("series", serieId, serieNombre, seriePortada, siguiente.id, siguiente.nombre))
                else Historial.quitar(this, lista.id, "series", serieId)
            } else {
                Historial.guardar(this, lista.id, Visto("series", serieId, serieNombre, seriePortada, item.id, item.nombre, pos, dur))
            }
        }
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
        // Cierra la emisión actual antes de abrir la nueva: el servidor no llega a ver dos conexiones a la vez.
        p.stop()
        p.seekToDefaultPosition(pos)
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        p.playWhenReady = true
    }

    private fun zapear(paso: Int) {
        val p = player ?: return
        p.stop()
        val n = p.mediaItemCount
        if (n == 0) return
        p.seekToDefaultPosition(((p.currentMediaItemIndex + paso) % n + n) % n)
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
                KeyEvent.KEYCODE_GUIDE -> { actualItem()?.let { Dialogos.guia(this, lista, it) }; return true }
                KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_MENU -> { opciones(); return true }
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> { teclear(event.keyCode - KeyEvent.KEYCODE_0); return true }
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> { teclear(event.keyCode - KeyEvent.KEYCODE_NUMPAD_0); return true }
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
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> { opciones(); return true }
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

/**
 * Reintentos internos del reproductor: como mucho uno por fallo y con 3 s de pausa. Por defecto reintenta varias
 * veces casi seguidas, y cada intento es una conexión nueva que el servidor puede contar como simultánea.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PausaEntreReintentos : DefaultLoadErrorHandlingPolicy(1) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val base = super.getRetryDelayMsFor(loadErrorInfo)
        return if (base == C.TIME_UNSET) C.TIME_UNSET else 3000L
    }
}
