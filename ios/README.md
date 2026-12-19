# Reproductor IPTV para iPad

Versión para iPad de la app Android, hecha en SwiftUI y con VLC (MobileVLCKit) para reproducir: TS, M3U8, MKV, MP4…

## Qué incluye
- Mismo diseño: cristal oscuro, menú lateral flotante, tarjetas horizontales estilo Apple TV y tema claro gris azulado (Ajustes → Apariencia).
- Listas Xtream (servidor, usuario y contraseña) y M3U con guía XMLTV.
- Directo con logo, programa actual, progreso y siguiente; mantén pulsado un canal para fijarlo, subirlo, bajarlo, ocultarlo o ver su programación.
- Orden de los diales de Movistar Plus+ (dial 9 = 7RM), una versión de cada canal, y «Ordenar y optimizar canales».
- Nombres y logos limpios (colección tv-logos).
- Reproductor: desliza arriba/abajo para cambiar de canal, toca para ver la barra; «Canales» y «Guía».
- Reconexión automática: 2 reintentos esperando a que el servidor libere la conexión y, si sigue fallando, otra versión del mismo canal. Antes de abrir se comprueba que la cuenta tenga una conexión libre.
- Películas y series con «Seguir viendo», ficha de serie, temporadas y episodios; al acabar un episodio empieza el siguiente.
- Buscar sin tildes, ocultar grupos/canales, ocultar lo que no está en castellano, comprobar canales, actualización automática (12 h, 24 h o semanal).

## Conseguir el .ipa (sin Mac)
1. Pestaña **Actions** → **Compilar iPad (IPA)** (se lanza solo al subir cambios en `ios/`, o con **Run workflow**).
2. Al terminar en verde, descarga el artefacto **ReproductorIPTV-iPad** (un .zip con `ReproductorIPTV-iPad.ipa`).

## Instalar gratis
**Sideloadly** (Windows): conecta el iPad por cable, arrastra el .ipa, pon tu Apple ID y pulsa Start. En el iPad: Ajustes → General → VPN y gestión de dispositivos → confía en tu Apple ID. En iPadOS 16 o posterior activa también Ajustes → Privacidad y seguridad → **Modo desarrollador**.

**AltStore**: instala AltServer en el PC y AltStore en el iPad; luego en AltStore → My Apps → «+» y elige el .ipa.

Con un Apple ID gratuito la firma dura **7 días**: vuelve a instalar (o «Refresh» en AltStore) antes de que caduque. Tus listas y ajustes se conservan si reinstalas encima sin borrar la app.
