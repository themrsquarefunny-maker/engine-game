# Motor v14 — versión ultra optimizada

Motor de juegos de píxeles reducido a lo esencial, de bajísimo peso.

- **Lienzo de 64 x 64 píxeles como máximo.** El juego se dibuja a tamaño exacto de píxeles y se amplía con escala entera (pixel-perfect, sin interpolación).
- **Solo 2 eventos:** Al iniciar y Al presionar.
- **Solo 2 bloques:** Cambiar variables y Cambiar imagen (BOOL, con visibilidad true/false o variable booleana).
- **Solo 3 nodos:** Image, Label y Color.
- **Exportación optimizada a píxeles:** las imágenes del APK se reducen con factor entero hasta 64 px por lado y se guardan sin pérdida (WebP/PNG).
- **Sin opciones inútiles:** se eliminaron video, sonido, animaciones, físicas, colisiones, cámara, funciones, enums, clonado, tween, autoload, deshacer/rehacer y el recortador de assets.
- `motor-v14.zip` incluye el APK del editor y `DOCUMENTACION.txt`.
