# Se conserva todo el código propio de la app (por prudencia: así la optimización no puede romper nada nuestro).
-keep class es.iptv.reproductor.** { *; }
# Mensajes de error más útiles si algo falla.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
