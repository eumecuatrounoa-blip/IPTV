package es.iptv.reproductor

/**
 * Orden de los canales según los diales de Movistar Plus+.
 * En el dial 9 va 7 Región de Murcia. Las demás autonómicas (dial 9 de otras comunidades y dial 10),
 * los canales "pop-up" y los de alquiler no se incluyen: lo que no está aquí va detrás, en el orden de la lista.
 * Cada entrada: dial, nombre y, si hace falta, otros nombres con los que suele aparecer en las listas IPTV.
 */
object Diales {
    class Dial(val numero: Int, val nombre: String, vararg val otros: String)

    val LISTA = listOf(
        Dial(1, "La 1", "la1", "tve 1", "tve1", "tve la 1", "tve"),
        Dial(2, "La 2", "la2", "tve 2", "tve2", "tve la 2"),
        Dial(3, "Antena 3", "antena3"),
        Dial(4, "Cuatro"),
        Dial(5, "Telecinco", "tele 5", "tele5"),
        Dial(6, "La Sexta", "lasexta", "sexta"),
        Dial(7, "Movistar Plus+", "movistar", "movistarplus", "m plus", "0", "movistar plus 0", "movistar 0", "m 0"),
        Dial(8, "Vamos", "m vamos", "vamos por m", "movistar vamos", "movistar plus vamos"),
        Dial(9, "7 TV Región Murcia", "7rm", "7 rm", "la 7", "la7", "7tv", "7", "7 region de murcia", "7tv region de murcia", "7 tv region de murcia", "la 7 region de murcia", "7 murcia"),
        Dial(12, "Estrenos por M+"),
        Dial(13, "Hits por M+"),
        Dial(14, "Originales por M+"),
        Dial(17, "Documentales por M+"),
        Dial(20, "Clásicos por M+"),
        Dial(21, "Acción por M+"),
        Dial(22, "Comedia por M+"),
        Dial(23, "Drama por M+"),
        Dial(24, "Indie por M+"),
        Dial(25, "Cine Español por M+"),
        Dial(26, "HBO Max Avances"),
        Dial(27, "SkyShowtime 1", "skyshowtime"),
        Dial(28, "Flixolé 1", "flixole"),
        Dial(29, "Flixolé 2"),
        Dial(30, "TCM"),
        Dial(31, "AXN Movies"),
        Dial(32, "BBC Series"),
        Dial(34, "BBC Top Gear", "top gear"),
        Dial(36, "BeMad", "be mad"),
        Dial(37, "Star Channel", "star"),
        Dial(38, "AXN"),
        Dial(39, "Warner TV", "warner"),
        Dial(40, "Comedy Central"),
        Dial(41, "Calle 13"),
        Dial(42, "Cosmo"),
        Dial(43, "Syfy", "syfy espana"),
        Dial(44, "Veo7", "veo 7"),
        Dial(45, "Trece", "13 tv", "trece tv"),
        Dial(46, "Energy"),
        Dial(47, "FDF", "factoria de ficcion"),
        Dial(48, "Neox"),
        Dial(49, "Atreseries"),
        Dial(50, "Vamos por M+ ", "vamos 1"),
        Dial(51, "Vamos 2 por M+"),
        Dial(52, "Primera Federación"),
        Dial(54, "LaLiga por M+", "laliga", "la liga"),
        Dial(55, "DAZN LaLiga", "dazn la liga"),
        Dial(56, "LaLiga TV Hypermotion", "laliga hypermotion", "hypermotion"),
        Dial(57, "LaLiga 2 por M+", "la liga 2"),
        Dial(58, "DAZN La Liga 2", "dazn laliga 2"),
        Dial(59, "LaLiga TV Hypermotion 2", "laliga hypermotion 2", "hypermotion 2"),
        Dial(60, "Liga de Campeones por M+", "liga de campeones 1", "champions"),
        Dial(61, "Liga de Campeones 2 por M+", "champions 2"),
        Dial(62, "Liga de Campeones 3 por M+", "champions 3"),
        Dial(63, "Deportes por M+", "deportes 1"),
        Dial(64, "Deportes 2 por M+"),
        Dial(65, "Deportes 3 por M+"),
        Dial(66, "Ellas Vamos por M+", "ellas vamos"),
        Dial(67, "Golf por M+", "golf"),
        Dial(68, "Golf 2 por M+", "golf 2"),
        Dial(69, "DAZN F1", "f1"),
        Dial(70, "DAZN 1"),
        Dial(71, "DAZN 2"),
        Dial(72, "Eurosport 1", "eurosport"),
        Dial(73, "Eurosport 2"),
        Dial(74, "GOL", "gol play", "gol mundial"),
        Dial(75, "Teledeporte", "tdp"),
        Dial(76, "Real Madrid TV"),
        Dial(77, "Caza y Pesca TV"),
        Dial(78, "Iberalia TV"),
        Dial(79, "El Garage TV"),
        Dial(81, "UBEAT"),
        Dial(82, "National Geographic", "nat geo"),
        Dial(83, "Nat Geo Wild", "national geographic wild"),
        Dial(84, "BBC History"),
        Dial(85, "Discovery", "discovery channel"),
        Dial(86, "BBC Earth"),
        Dial(87, "DAZN Baloncesto"),
        Dial(88, "DAZN Baloncesto 2"),
        Dial(89, "DMAX"),
        Dial(90, "DAZN Baloncesto 3"),
        Dial(92, "BBC Food"),
        Dial(93, "BBC Lifestyle"),
        Dial(94, "DKiss", "d kiss"),
        Dial(95, "Divinity"),
        Dial(96, "Nova"),
        Dial(97, "Mega"),
        Dial(98, "Ten"),
        Dial(110, "BabyTV", "baby tv"),
        Dial(111, "Disney Junior", "disney jr"),
        Dial(113, "Nick Jr", "nick junior"),
        Dial(114, "Nickelodeon"),
        Dial(115, "DreamWorks", "dreamworks channel"),
        Dial(117, "Boing"),
        Dial(118, "Clan TVE", "clan"),
        Dial(120, "MTV España", "mtv"),
        Dial(123, "Mezzo"),
        Dial(124, "Mezzo Live HD", "mezzo live"),
        Dial(125, "Stingray Classica"),
        Dial(127, "Canal 24 H.", "24h", "24 h", "24 horas", "canal 24 horas", "canal 24h", "tve 24h", "tve 24 horas", "24h tve", "la 24h"),
        Dial(128, "BBC World", "bbc world news"),
        Dial(129, "CNN Int.", "cnn international", "cnn"),
        Dial(131, "Euronews"),
        Dial(132, "Al Jazeera English", "al jazeera"),
        Dial(133, "France 24 (FR)", "france 24"),
        Dial(135, "1 + 1 International"),
        Dial(136, "CNBC Eur.", "cnbc europe", "cnbc"),
        Dial(137, "TV5 Monde", "tv5"),
        Dial(138, "Bloomberg"),
        Dial(139, "El Toro TV"),
        Dial(140, "Negocios TV"),
        Dial(141, "CGTN Español"),
        Dial(142, "CGTN Documentary"),
        Dial(143, "CGTN English"),
        Dial(147, "Cubavisión"),
        Dial(148, "TeleSUR"),
        Dial(149, "EWTN"),
        Dial(167, "LaLiga 3 por M+"),
        Dial(168, "LaLiga 4 por M+"),
        Dial(169, "LaLiga 5 por M+"),
        Dial(178, "LaLiga TV Hypermotion 3", "hypermotion 3"),
        Dial(180, "M+ Liga de Campeones 4", "liga de campeones 4"),
        Dial(181, "M+ Liga de Campeones 5", "liga de campeones 5"),
        Dial(182, "M+ Liga de Campeones 6", "liga de campeones 6"),
        Dial(183, "M+ Liga de Campeones 7", "liga de campeones 7"),
        Dial(184, "M+ Liga de Campeones 8", "liga de campeones 8"),
        Dial(185, "M+ Liga de Campeones 9", "liga de campeones 9"),
        Dial(186, "M+ Liga de Campeones 10", "liga de campeones 10"),
        Dial(191, "M+ Deportes 4", "deportes 4"),
        Dial(192, "M+ Deportes 5", "deportes 5"),
        Dial(193, "M+ Deportes 6", "deportes 6"),
        Dial(194, "M+ Deportes 7", "deportes 7"),
        Dial(196, "DAZN 3"),
        Dial(197, "DAZN 4"),
    )

    /**
     * Nombres posibles de cada dial ya normalizados ("|ES| M+ ESTRENOS HD" -> "m estrenos").
     * Para los canales "por M+" se añaden las formas habituales: "M+ X", "Movistar X", "Movistar+ X" y "X".
     */
    val ALIAS: List<Set<String>> by lazy {
        LISTA.map { d ->
            val nombres = LinkedHashSet<String>()
            (listOf(d.nombre) + d.otros).forEach { n ->
                val base = Orden.limpiar(n)
                if (base.isEmpty()) return@forEach
                nombres.add(base)
                listOf(" por m", " por movistar").forEach { sufijo ->
                    if (base.endsWith(sufijo)) {
                        val x = base.removeSuffix(sufijo).trim()
                        nombres.addAll(listOf(x, "m $x", "m plus $x", "movistar $x", "movistar plus $x", "$x m", "$x movistar"))
                    }
                }
                if (base.startsWith("m ")) {
                    val x = base.removePrefix("m ").trim()
                    nombres.addAll(listOf(x, "movistar $x", "movistar plus $x", "$x por m"))
                }
            }
            nombres
        }
    }
}
