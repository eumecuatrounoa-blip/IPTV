package es.iptv.reproductor

/**
 * Nombres limpios y logos propios para los canales.
 * - Nombre: sin prefijos de la lista ("ES:", "|ES|", "TV:"...) ni etiquetas de calidad (HD, FHD, SD, 4K...).
 *   Si el canal está en los diales de Movistar Plus+, se usa su nombre oficial ("La 1", "Antena 3"...).
 * - Logo: si el canal está en la colección pública tv-logo/tv-logos (canales de España), se descarga de ahí;
 *   si no, el de la lista.
 */
object Logos {
    private const val BASE = "https://raw.githubusercontent.com/tv-logo/tv-logos/main/countries/spain/"

    /** Logos disponibles (nombre de archivo sin "-es.png"). */
    private val DISPONIBLES: Set<String> = hashSetOf("24h", "3-24", "7-television-region-de-murcia", "8tv", "a-punt", "accion-por-movistar-plus", "all-flamenco-4k", "amc-break", "amc-crime", "amc", "amc-selekt", "andalucia-tv", "antena-3", "antena-3-hd", "aragon-tv", "atreseries", "axn", "axn-hd", "axn-movies", "axn-movies-hd", "axn-white", "axn-white-hd", "baby-tv", "barca-tv", "be-mad-tv", "be-mad-tv-hd", "beteve", "betis-tv", "blaze", "boing", "bom-cine", "calle-13", "canal-11-la-palma", "canal-4-tenerife", "canal-cocina", "canal-extremadura", "canal-futbol-replay", "canal-galeria", "canal-hollywood", "canal-panda", "canal-sur-1", "canal-sur-2", "canal-sur-andalucia", "castilla-de-mancha", "caza-y-pesca", "cazavision", "cero", "cgtn-espanol", "cine-espanol-por-movistar-plus", "cine-por-movistar-plus", "clan", "clasicos-por-movistar-plus", "comedia-por-movistar-plus", "comedy-central", "comedy-central-hd", "cosmo", "cuatro", "cuatro-hd", "dark", "dazn-1", "dazn-2", "dazn-3", "dazn-4", "dazn", "dazn-f1-4k", "dazn-f1", "dazn-laliga-2", "dazn-laliga-3", "dazn-laliga-4", "dazn-laliga-5", "dazn-laliga", "decasa", "deportes-2-por-movistar-plus", "deportes-3-por-movistar-plus", "deportes-4-por-movistar-plus", "deportes-5-por-movistar-plus", "deportes-6-por-movistar-plus", "deportes-7-por-movistar-plus", "deportes-8-por-movistar-plus", "deportes-por-movistar-plus", "discovery-channel", "discovery-channel-hd", "disney-channel", "disney-jr", "divinity", "dkiss", "dmax", "documentales-por-movistar-plus", "drama-por-movistar-plus", "dreamworks-channel", "el-33", "el-toro-tv", "ellas-vamos-por-movistar-plus", "energy", "escapa-tv", "esport-3", "etb-basque", "etb1", "etb2", "etb3", "etb4", "eurosport-1", "eurosport-1-hd", "eurosport-2", "eurosport-2-hd", "extreme-sports-channel", "fashion-tv", "fast-and-fun-box", "fast-and-fun-box-hd", "fdf", "fibracat-tv", "fibwi4", "fight-box", "fight-box-hd", "fight-sports", "fox", "fox-life", "galicia-2", "galicia", "game-toon", "game-toon-hd", "garage-tv", "gol", "gol-play", "golf-2-por-movistar-plus", "golf-por-movistar-plus", "historia", "historia-hd", "horse-tv", "ib3", "iberalia-tv", "indie-por-movistar-plus", "inti", "la-ocho", "la7", "la8", "laliga-hdr-2-por-movistar-plus", "laliga-hdr-por-movistar-plus", "laliga-tv-2-por-movistar-plus", "laliga-tv-3-por-movistar-plus", "laliga-tv-4-por-movistar-plus", "laliga-tv-5-por-movistar-plus", "laliga-tv-6-por-movistar-plus", "laliga-tv-7-por-movistar-plus", "laliga-tv-hypermotion-2", "laliga-tv-hypermotion-3", "laliga-tv-hypermotion-4", "laliga-tv-hypermotion-5", "laliga-tv-hypermotion", "laliga-tv-por-movistar-plus", "laliga-tv-uhd-por-movistar-plus", "laotra", "lasexta", "liga-de-campeones-10-por-movistar-plus", "liga-de-campeones-11-por-movistar-plus", "liga-de-campeones-12-por-movistar-plus", "liga-de-campeones-13-por-movistar-plus", "liga-de-campeones-14-por-movistar-plus", "liga-de-campeones-15-por-movistar-plus", "liga-de-campeones-16-por-movistar-plus", "liga-de-campeones-17-por-movistar-plus", "liga-de-campeones-2-hdr-por-movistar-plus", "liga-de-campeones-2-uhd-por-movistar-plus", "liga-de-campeones-3-por-movistar-plus", "liga-de-campeones-4-por-movistar-plus", "liga-de-campeones-5-por-movistar-plus", "liga-de-campeones-6-por-movistar-plus", "liga-de-campeones-7-por-movistar-plus", "liga-de-campeones-8-por-movistar-plus", "liga-de-campeones-9-por-movistar-plus", "liga-de-campeones-hdr-por-movistar-plus", "liga-de-campeones-por-movistar-plus", "liga-de-campeones-uhd-por-movistar-plus", "localia", "lolly-kids", "love-nature", "lux-mallorca-tv", "mega", "mezzo", "mezzo-live", "mirame-tv", "moto-adv", "movistar-plus", "mtv-00s", "mtv", "mtv-live", "musica-por-movistar-plus", "my-zen-tv", "national-geographic", "national-geographic-hd", "national-geographic-wild", "national-geographic-wild-hd", "nautical-channel", "navarra-television-2", "navarra-television", "negocios", "neox", "neox-hd", "nick-jr", "nickelodeon", "nova", "odisea-4k", "odisea", "odisea-hd", "originales-por-movistar-plus", "out-tv", "paramount-network", "paramount-network-hz", "playboy-tv", "popular-tv-cantabria", "popular-tv-la-rioja", "popular-tv-melilla", "qwest-tv-mix", "real-madrid-tv", "rtvce", "run-time", "selekt", "series-por-movistar-plus", "sol-musica", "somos", "speed-factor", "squirrel-dos", "star", "stingray-classica", "stingray-djazz", "stingray-festival-4k", "stingray-iconcerts", "sundance-tv", "super3-el-33", "super3", "suspense-por-movistar-plus", "syfy", "syfy-hz", "tcm", "tdp", "tef-televisio-deivissa-i-formentera", "tele-madrid", "telecinco", "television-canaria", "television-melilla", "television-murciana", "ten", "tnt", "toros", "tpa", "tpa7", "tpa8", "tpa9", "trace-sport-stars", "trece", "tv3-cat", "tve-1", "tve-2-cat", "tve-2", "tvr", "u-beat", "vamos-por-movistar-plus", "veo7", "viajar", "viajar-hd", "warner-tv", "xtrm")

    /** Nombres de canal que no se pueden deducir del nombre limpio. */
    private val PROPIOS = mapOf(
        "la 1" to "tve-1", "la 2" to "tve-2", "tve 1" to "tve-1", "tve 2" to "tve-2", "la sexta" to "lasexta",
        "7 tv region murcia" to "7-television-region-de-murcia", "7rm" to "7-television-region-de-murcia",
        "movistar plus" to "movistar-plus", "vamos" to "vamos-por-movistar-plus", "telemadrid" to "tele-madrid",
        "24h" to "24h", "canal 24 horas" to "24h", "teledeporte" to "tdp", "be mad" to "be-mad-tv", "bemad" to "be-mad-tv",
        "trece" to "trece", "13tv" to "trece", "disney junior" to "disney-jr", "castilla la mancha" to "castilla-de-mancha",
        "cmm" to "castilla-de-mancha", "tv3" to "tv3-cat", "a punt" to "a-punt", "canal sur" to "canal-sur-1",
    )

    private val cacheNombre = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** El nombre del dial de Movistar (si lo es) o el nombre sin prefijos ni calidades. */
    fun nombre(original: String): String = cacheNombre.getOrPut(original) {
        val base = Orden.limpiar(original)
        val i = Diales.ALIAS.indexOfFirst { base in it }
        if (i >= 0) Diales.LISTA[i].nombre else limpiarVisible(original)
    }

    private val PREFIJO = Regex("""^\s*(?:[\[(|]?\s*[A-Za-z]{2,6}\s*[\])|]\s*|[A-Za-z]{2,6}\s*[:|]\s*|[A-Z]{2,3}\s+-\s+)+""")
    private val ETIQUETA = Regex("""(?i)(?:[\s\-|]+|^)(?:FHD|UHD|HD|SD|4K|8K|HEVC|H\.?26[45]|1080[pi]?|720p?|50\s?FPS|60\s?FPS|BACKUP|BK|VIP|LQ|HQ|\(?(?:BACKUP|ALT)\)?)(?=$|[\s\-|)\]])""")
    private val SUPERINDICES = Regex("[\u00B2\u00B3\u00B9\u02B0-\u02FF\u1D00-\u1DBF\u2070-\u209F\u1D2C-\u1D6A]+")

    private fun limpiarVisible(n: String): String {
        var s = SUPERINDICES.replace(n, " ")
        s = PREFIJO.replace(s, "")
        repeat(3) { s = ETIQUETA.replace(s, "") }
        s = s.replace(Regex("\\s+"), " ").trim().trim('-', '|', ':', ' ')
        if (s.isEmpty()) return n.trim()
        // TODO EN MAYÚSCULAS -> como título, salvo siglas cortas ("AMC CRIME" -> "AMC Crime")
        if (s == s.uppercase() && s.any { it.isLetter() })
            s = s.split(" ").joinToString(" ") { w -> if (w.length > 4) w.lowercase().replaceFirstChar { it.uppercase() } else w }
        return s
    }

    // Prefijos de películas y series: solo códigos conocidos de país, plataforma o calidad, solos o combinados
    // ("ES - ", "|ES|", "ES:", "4K-NF - ", "NF-DO - "...). Así "CSI: Miami" o "9-1-1: Lone Star" quedan como están.
    private const val CODIGO = "(?:ES|ESP|SP|EN|ENG|UK|US|USA|LAT|LATAM|MX|AR|CO|CL|FR|IT|DE|PT|BR|NL|PL|TR|RU|JP|KR|IN|4K|8K|UHD|FHD|HD|SD|HDR|3D|NF|NFX|NETFLIX|AMZ|AMZN|PRIME|HBO|MAX|HBOMAX|DSNY|DSN|DSNP|DISNEY|DIS|APL|APPLE|ATV|ATVP|SKY|MOV|MOVISTAR|M\\+|PAR|PARAMOUNT|STAR|FLM|FILMIN|RTVE|ATR|ATRES|MITELE|DO|DOC|DOCU|VO|VOS|VOSE|MULTI|TOP|NEW|KIDS|INF)"
    private const val FICHA = "$CODIGO(?:[-_/ ]$CODIGO)*"
    private val PREFIJO_VOD = Regex("""^\s*(?:[\[(|]\s*$FICHA\s*[\])|]\s*[-:|]?\s*|$FICHA\s*[:|]\s*|$FICHA\s*-\s+)+""")
    private val ANIO = Regex("""\s*[(\[]((?:19|20)\d{2})[)\]]\s*$""")

    // Etiquetas de calidad o idioma: entre corchetes/paréntesis (cualquier forma), o sueltas al final solo en MAYÚSCULAS
    // (así "Un amor nuevo" no pierde "nuevo").
    private val ETIQUETA_VOD = "4K|8K|UHD|FHD|HD|SD|HDR10\\+?|HDR|DV|DOLBY VISION|1080P|720P|2160P|HEVC|H\\.?26[45]|X26[45]|MULTI(?:[ -]?SUB)?|MULTIAUDIO|DUAL(?:[ -]?AUDIO)?|VOSE|VOS|VO|SUB(?:S|TITULADA|TITULADO)?|LAT(?:INO)?|CAST(?:ELLANO)?|ESP(?:A[NÑ]OL)?|SPANISH|ESTRENO|NUEVO|NEW|CAM|TS|SCREENER"
    private val ETIQUETA_VOD_CAJA = Regex("""(?i)\s*[\[(](?:\s*(?:$ETIQUETA_VOD)\s*[,/|+ -]*)+[\])]""")
    private val ETIQUETA_VOD_FINAL = Regex("""(?:\s+[-|]?\s*(?:$ETIQUETA_VOD))+\s*$""")

    /** "ES - Un plan perfecto [4K] (2026)" -> ("Un plan perfecto", "2026"). */
    fun tituloVod(n: String): Pair<String, String?> = cacheVod.getOrPut(n) {
        var s = PREFIJO_VOD.replace(SUPERINDICES.replace(n, " "), "").trim()
        s = ETIQUETA_VOD_CAJA.replace(s, "").trim()
        var anio: String? = null
        repeat(2) {
            ANIO.find(s)?.let { m -> anio = anio ?: m.groupValues[1]; s = s.substring(0, m.range.first).trim() }
            s = ETIQUETA_VOD_FINAL.replace(s, "").trim().trimEnd('-', '|', ':').trim()
        }
        (s.ifEmpty { n.trim() }) to anio
    }

    fun titulo(n: String) = tituloVod(n).first

    private val cacheVod = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String?>>()

    private val cacheLogo = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Logo de la colección tv-logos si el canal está; si no, el de la lista. */
    fun de(item: Item): String = cacheLogo.getOrPut(item.nombre + "\u0000" + item.logo) {
        val base = Datos.normalizar(nombre(item.nombre)).replace("+", " plus").replace(Regex("[^a-z0-9]+"), " ").trim()
        val candidatos = listOfNotNull(
            PROPIOS[base],
            base.replace(" por m plus", " por movistar plus").replace(" ", "-"),
            base.replace(" ", "-"),
            base.replace(" ", ""),
        )
        candidatos.firstOrNull { it in DISPONIBLES }?.let { BASE + it + "-es.png" } ?: item.logo
    }
}
