# Editor de video accesible

App de Android muy sencilla para personas ciegas o con baja visión.
Una sola pantalla, botones grandes con texto claro y avisos hablados del progreso (funciona con TalkBack).

## Qué hace
- Elegir un video del teléfono
- Recortar (segundo de inicio y de fin)
- Quitar el sonido del video
- Guardar solo el audio del video (archivo .m4a)
- Hacer el video más liviano (480p), útil para mandarlo por WhatsApp
- Unir dos videos (el segundo va después del primero)
- Abrir o compartir el último resultado

Todo se procesa dentro del teléfono con Media3 Transformer, la librería gratuita de Google. No usa internet, servidores ni claves.
Los resultados se guardan en Movies/EditorAccesible (videos) y Music/EditorAccesible (audios).
Requiere Android 10 o superior.

## Cómo obtener el APK con GitHub Actions
1. Crea un repositorio nuevo en GitHub.
2. Sube TODO el contenido de esta carpeta, manteniendo las carpetas (incluida .github y app).
3. Entra a la pestaña Actions. La compilación empieza sola al subir los archivos (o ejecuta "Compilar APK" con Run workflow).
4. Cuando termine, abre la ejecución y descarga el archivo EditorAccesible-APK (viene en un zip con app-debug.apk dentro).
5. Instala el APK en el teléfono (hay que permitir instalar apps de origen desconocido).

### Subir desde el teléfono con Termux
    pkg install git unzip
    unzip EditorAccesible.zip
    cd EditorAccesible
    git init
    git add .
    git commit -m "Editor accesible"
    git branch -M main
    git remote add origin https://github.com/TU_USUARIO/TU_REPO.git
    git push -u origin main
(GitHub te pedirá tu usuario y un token personal como contraseña.)

## Si falla la compilación
Abre la ejecución fallida en Actions, copia el error del paso "Compilar" y envíaselo a Claude para que lo corrija.
