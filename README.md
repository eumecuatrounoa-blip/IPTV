# Reproductor IPTV (castellano) — móvil Android y Android TV

## Aspecto
Pestañas arriba en la TV y en tablets (barra abajo en el móvil): **Directo · Guía TV · Películas · Series · Buscar · Ajustes**.
- **Directo**: canales con logo, programa actual, barra de progreso y lo siguiente; grupos en botones arriba.
- **Guía TV**: rejilla de canales × horas (3 horas, avanza o retrocede por horas), con la línea roja de «ahora».
- **Películas / Series**: estilo plataformas de streaming: un destacado arriba y filas de carátulas («Mejor valoradas» y una por grupo), ordenadas por nota.
- **Reproductor**: barra de información (logo, «EN DIRECTO», programa, progreso, siguiente). Con el mando: arriba = canal siguiente, abajo = anterior, OK muestra la información, izquierda abre la lista de canales, INFO/MENÚ abre la guía del canal.
- **Ajustes** (aquí está también «Gestionar listas»; al abrir la app se va al último canal o al menú): comprobar qué canales funcionan (y ocultar los que no), ocultar grupos y canales, elegir la versión más estable de cada generalista, actualizar la lista o cambiar de lista.
- **Orden**: La 1, La 2, Antena 3, Cuatro, Telecinco, laSexta, 7RM y 24 Horas salen primero. Mantén pulsado un canal para ponerlo entre los primeros, subirlo, bajarlo u ocultarlo.

## Qué hace
- **Listas**: cuentas Xtream (servidor, usuario y contraseña) y listas M3U por enlace (con guía EPG opcional).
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
- **+ Añadir lista** → elige Xtream o M3U.
- Si un canal Xtream no se reproduce, edita la lista y cambia **TS ↔ M3U8**.
- **Opciones** de una lista: editar, actualizar (vuelve a descargar todo) o eliminar.
- La guía de las listas M3U/TDT se guarda 12 horas; «Actualizar» la renueva.


- **Idioma**: Ajustes → «Ocultar lo que no está en castellano» detecta los grupos y contenidos marcados en otro idioma (EN, FR, UK, latino, VOSE…) y los oculta tras confirmar.
- **Orden de canales**: según los diales de Movistar Plus+ (dial 9 = 7RM), una versión de cada canal; lo que no está en los diales va detrás.
- **Series**: ficha al estilo de las plataformas (cabecera con carátula, «Ver» o «Reanudar», temporadas y episodios con imagen, duración, sinopsis y lo ya visto).
- **Seguir viendo**: películas y series guardan por dónde ibas; aparecen en la fila «Seguir viendo» y se reanudan solas en ese punto.
- **Número de canal**: en Directo o viendo un canal, teclea el número con el mando (p. ej. 9 = 7RM).
- **Reconexión automática**: si un canal se corta, se reintenta y, si sigue fallando, pasa a otra versión del mismo canal.
- **Opciones del reproductor** (botón Menú del mando o «Opciones»): audio, subtítulos y formato de imagen (ajustar, rellenar, estirar).
- **Copia de seguridad**: Ajustes → guardar / recuperar (listas, ocultos, orden, «Seguir viendo»). En Fire TV se guarda en la carpeta Descargas.
- **Tipografía**: Inter (licencia SIL Open Font, ver `licencias/Inter-OFL.txt`), la libre más parecida a la San Francisco de Apple.
