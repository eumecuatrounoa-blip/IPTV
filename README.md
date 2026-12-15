# Reproductor IPTV (castellano) — móvil Android y Android TV

## Aspecto
Menú lateral en la TV y en tablets (abajo en el móvil): **Directo · Guía TV · Películas · Series · Buscar · Ajustes**.
- **Directo**: canales con logo, programa actual, barra de progreso y lo siguiente; grupos en botones arriba.
- **Guía TV**: rejilla de canales × horas (3 horas, avanza o retrocede por horas), con la línea roja de «ahora».
- **Películas / Series**: carteles por grupo; las series abren su ficha con temporadas y episodios.
- **Reproductor**: barra de información (logo, «EN DIRECTO», programa, progreso, siguiente). Con el mando: arriba/abajo cambian de canal, OK muestra la información, izquierda abre la lista de canales, INFO/MENÚ abre la guía del canal.
- **Ajustes**: ocultar grupos y canales, actualizar la lista o cambiar de lista.

## Qué hace
- **Listas**: cuentas Xtream (servidor, usuario y contraseña), listas M3U por enlace y **TDT España** (canales gratuitos y legales de TDTChannels, con guía).
- **TV en directo**, **Películas** y **Series** (temporadas y episodios; al acabar un episodio sigue el siguiente).
- **Guía de programación**: en cada canal se ve lo que se emite ahora y lo siguiente; el botón **Guía** muestra la programación completa con su descripción. En el reproductor aparece al cambiar de canal.
- **Editar → ocultar/mostrar** grupos y canales (también películas y series), con «Mostrar todos» / «Ocultar todos».
- Buscador sin importar tildes.
- Mando de la TV: arriba/abajo o CH+/CH- cambian de canal.

## Conseguir la APK con GitHub
1. Crea un repositorio (puede ser privado) y sube todo el contenido, **incluida la carpeta oculta `.github`**.
2. Pestaña **Actions** → espera el check verde → descarga **ReproductorIPTV-APK**.
3. Instala `ReproductorIPTV.apk` (en la TV, con «Downloader» o un USB; activa «Orígenes desconocidos»).

## Uso
- **+ Añadir lista** → elige Xtream, M3U o TDT España.
- Si un canal Xtream no se reproduce, edita la lista y cambia **TS ↔ M3U8**.
- **Opciones** de una lista: editar, actualizar (vuelve a descargar todo) o eliminar.
- La guía de las listas M3U/TDT se guarda 12 horas; «Actualizar» la renueva.

## Fuentes de TDT España
- Lista: https://www.tdtchannels.com/lists/tv.m3u8
- Guía: https://www.tdtchannels.com/epg/TV.xml.gz
